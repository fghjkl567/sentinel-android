package dev.sentinel.android

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.io.File
import java.io.RandomAccessFile
import java.security.SecureRandom

internal data class DeviceWipeConfig(
    val factoryResetOnDuressEnabled: Boolean = false,
    val wipeExternalStorage: Boolean = false,
    val overwriteSentinelFilesBeforeDelete: Boolean = true
)

enum class WipeAttemptStatus {
    DISABLED,
    ADMIN_NOT_ACTIVE,
    INVOKED,
    BLOCKED_BY_OS
}

internal interface DevicePolicyInvoker {
    fun isAdminActive(admin: ComponentName): Boolean
    fun wipeData(flags: Int)
    fun removeActiveAdmin(admin: ComponentName)
}

internal class AndroidDevicePolicyInvoker(context: Context) : DevicePolicyInvoker {
    private val dpm = context.applicationContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

    override fun isAdminActive(admin: ComponentName): Boolean =
        runCatching { dpm?.isAdminActive(admin) == true }.getOrDefault(false)

    override fun wipeData(flags: Int) {
        val manager = dpm ?: throw IllegalStateException("DevicePolicyManager unavailable")
        manager.wipeData(flags)
    }

    override fun removeActiveAdmin(admin: ComponentName) {
        runCatching { dpm?.removeActiveAdmin(admin) }
    }
}

/**
 * Coordinates opt-in full-device factory reset via Android's sanctioned DevicePolicyManager API
 * and best-effort random-byte overwrite of Sentinel-owned files prior to unlinking.
 *
 * Security & physics honesty:
 * - Modern eMMC/UFS flash uses FTL wear-leveling, so userspace apps cannot guarantee physical
 *   NAND cell overwrite. On Android 7+ (FBE), a factory reset cryptographically destroys the
 *   hardware-backed /data encryption keys in TEE/StrongBox, rendering userdata unrecoverable.
 * - Full device factory reset is strictly OFF by default and requires explicit user opt-in plus
 *   activation in Android's system Device Admin screen.
 */
internal class DeviceWipeCoordinator internal constructor(
    context: Context,
    private val invoker: DevicePolicyInvoker
) {
    constructor(context: Context) : this(context, AndroidDevicePolicyInvoker(context))

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    val adminComponent: ComponentName = ComponentName(app, SentinelDeviceAdminReceiver::class.java)

    fun loadConfig(): DeviceWipeConfig = DeviceWipeConfig(
        factoryResetOnDuressEnabled = prefs.getBoolean(KEY_FACTORY_RESET, false),
        wipeExternalStorage = prefs.getBoolean(KEY_WIPE_EXTERNAL, false),
        overwriteSentinelFilesBeforeDelete = prefs.getBoolean(KEY_OVERWRITE_FILES, true)
    )

    fun saveConfig(config: DeviceWipeConfig): DeviceWipeConfig {
        prefs.edit()
            .putBoolean(KEY_FACTORY_RESET, config.factoryResetOnDuressEnabled)
            .putBoolean(KEY_WIPE_EXTERNAL, config.wipeExternalStorage)
            .putBoolean(KEY_OVERWRITE_FILES, config.overwriteSentinelFilesBeforeDelete)
            .apply()
        return config
    }

    fun disableFactoryResetOnAdminRevoked() {
        prefs.edit().putBoolean(KEY_FACTORY_RESET, false).apply()
    }

    fun isDeviceAdminActive(): Boolean = invoker.isAdminActive(adminComponent)

    fun buildActivationIntent(isRussian: Boolean): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
        putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
        putExtra(
            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
            if (isRussian) {
                "Разрешает Sentinel выполнить системный заводской сброс (уничтожение ключей шифрования FBE всего устройства) ТОЛЬКО при явном вводе вашего Duress PIN."
            } else {
                "Allows Sentinel to trigger an Android factory reset (destroying hardware FBE encryption keys for the entire device) ONLY when your explicit Duress PIN is entered."
            }
        )
    }

    fun revokeDeviceAdmin() {
        disableFactoryResetOnAdminRevoked()
        invoker.removeActiveAdmin(adminComponent)
    }

    fun triggerFactoryResetIfAuthorized(): WipeAttemptStatus {
        val cfg = loadConfig()
        if (!cfg.factoryResetOnDuressEnabled) return WipeAttemptStatus.DISABLED
        if (!isDeviceAdminActive()) return WipeAttemptStatus.ADMIN_NOT_ACTIVE
        val flags = if (cfg.wipeExternalStorage) {
            DevicePolicyManager.WIPE_EXTERNAL_STORAGE
        } else {
            0
        }
        return try {
            invoker.wipeData(flags)
            WipeAttemptStatus.INVOKED
        } catch (_: SecurityException) {
            WipeAttemptStatus.BLOCKED_BY_OS
        } catch (_: Exception) {
            WipeAttemptStatus.BLOCKED_BY_OS
        }
    }

    companion object {
        private const val FILE = "sentinel_device_wipe_policy"
        private const val KEY_FACTORY_RESET = "factory_reset_on_duress"
        private const val KEY_WIPE_EXTERNAL = "wipe_external_storage"
        private const val KEY_OVERWRITE_FILES = "overwrite_sentinel_files"
        private const val MAX_OVERWRITE_BYTES = 16 * 1024 * 1024L

        fun overwriteFileBestEffort(file: File): Boolean {
            if (!file.isFile) return false
            val length = file.length()
            if (length <= 0L || length > MAX_OVERWRITE_BYTES) return false
            return runCatching {
                val rng = SecureRandom()
                val buf = ByteArray(4096)
                RandomAccessFile(file, "rws").use { raf ->
                    raf.seek(0L)
                    var remaining = length
                    while (remaining > 0L) {
                        val chunk = remaining.coerceAtMost(buf.size.toLong()).toInt()
                        rng.nextBytes(buf)
                        raf.write(buf, 0, chunk)
                        remaining -= chunk
                    }
                    raf.fd.sync()
                }
                true
            }.getOrDefault(false)
        }

        fun honestWipeExplanation(isRussian: Boolean): String = if (isRussian) {
            "Заводской сброс Android (Device Admin) криптографически уничтожает аппаратные ключи шифрования FBE всего раздела /data в TEE/StrongBox, делая данные невосстановимыми. Из-за wear-leveling флеш-памяти (UFS/eMMC) перезапись из приложения не гарантирует физическое затирание блоков NAND, но best-effort перезапись файлов Sentinel выполняется до удаления. На некоторых прошивках Android 14+ системный сброс через Device Admin может ограничиваться OEM — локальное стирание Sentinel сработает в любом случае."
        } else {
            "Android Factory Reset (Device Admin) cryptographically destroys hardware FBE encryption keys for /data in TEE/StrongBox, making userdata unrecoverable. Because flash storage (UFS/eMMC) uses FTL wear-leveling, userspace apps cannot guarantee physical NAND overwrite, though best-effort random overwrite runs on Sentinel files before deletion. Some Android 14+ OEM builds restrict legacy Device Admin wipeData — Sentinel's local cryptographic erasure still completes fail-closed."
        }
    }
}
