package dev.sentinel.android

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build

enum class EmergencyDeliveryStatus {
    DISABLED,
    INVALID_CONFIG,
    OFFLINE_NO_NETWORK,
    PREPARED_FOR_USER_DISPATCH,
    DISPATCHED,
    FAILED
}

data class EmergencyContactConfig(
    val enabled: Boolean = false,
    val recipient: String = "",
    val message: String = "",
    val lastStatus: EmergencyDeliveryStatus = EmergencyDeliveryStatus.DISABLED,
    val lastAttemptAtMs: Long? = null
)

data class EmergencyNotificationResult(
    val status: EmergencyDeliveryStatus,
    val detail: String,
    val attemptedAtMs: Long
)

/**
 * Explicit opt-in emergency contact notification helper (0.4).
 *
 * Security & honesty invariants:
 * - Disabled by default; never requests SEND_SMS or READ_CONTACTS.
 * - Never promises silent or guaranteed delivery.
 * - Reports explicit delivery state and handles offline / failure paths cleanly.
 */
internal class EmergencyContactNotifier internal constructor(
    private val context: Context,
    private val networkAvailable: () -> Boolean = { defaultNetworkAvailable(context) },
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val dispatcher: (recipient: String, message: String) -> Boolean = { recipient, message ->
        defaultIntentDispatch(context, recipient, message)
    }
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    fun loadConfig(): EmergencyContactConfig = EmergencyContactConfig(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        recipient = prefs.getString(KEY_RECIPIENT, "").orEmpty(),
        message = prefs.getString(KEY_MESSAGE, "").orEmpty(),
        lastStatus = prefs.getString(KEY_LAST_STATUS, null)
            ?.let { runCatching { EmergencyDeliveryStatus.valueOf(it) }.getOrNull() }
            ?: EmergencyDeliveryStatus.DISABLED,
        lastAttemptAtMs = prefs.getLong(KEY_LAST_ATTEMPT, 0L).takeIf { it > 0L }
    )

    fun saveConfig(enabled: Boolean, recipient: String, message: String): EmergencyContactConfig {
        val cleanRecipient = recipient.trim().take(64)
        val cleanMessage = message.trim().take(280)
        val nextStatus = if (!enabled) EmergencyDeliveryStatus.DISABLED else loadConfig().lastStatus
        prefs.edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putString(KEY_RECIPIENT, cleanRecipient)
            .putString(KEY_MESSAGE, cleanMessage)
            .putString(KEY_LAST_STATUS, nextStatus.name)
            .commit()
        return loadConfig()
    }

    fun clear(): Boolean = prefs.edit().clear().commit()

    fun notifyIfEnabled(isRussian: Boolean): EmergencyNotificationResult {
        val now = clockMs()
        val cfg = loadConfig()
        if (!cfg.enabled) {
            return recordStatus(
                EmergencyDeliveryStatus.DISABLED,
                if (isRussian) "Уведомление контакту выключено." else "Emergency contact notification is disabled.",
                now
            )
        }
        if (cfg.recipient.isBlank() || cfg.message.isBlank()) {
            return recordStatus(
                EmergencyDeliveryStatus.INVALID_CONFIG,
                if (isRussian) "Не указан контакт или текст сообщения." else "Recipient or emergency message is blank.",
                now
            )
        }
        if (!networkAvailable()) {
            return recordStatus(
                EmergencyDeliveryStatus.OFFLINE_NO_NETWORK,
                if (isRussian) {
                    "Нет активной связи: сообщение не отправлено. Скрытая или гарантированная доставка не поддерживается."
                } else {
                    "No active network connection: message was not sent. Silent or guaranteed delivery is not supported."
                },
                now
            )
        }
        val dispatched = runCatching { dispatcher(cfg.recipient, cfg.message) }.getOrDefault(false)
        return if (dispatched) {
            recordStatus(
                EmergencyDeliveryStatus.DISPATCHED,
                if (isRussian) {
                    "Передано в системный клиент сообщений. Подтверждение доставки зависит от оператора и ОС."
                } else {
                    "Handed off to the system messaging client. Actual delivery depends on carrier and OS."
                },
                now
            )
        } else {
            recordStatus(
                EmergencyDeliveryStatus.FAILED,
                if (isRussian) {
                    "Не удалось передать сообщение клиенту отправки."
                } else {
                    "Could not hand off message to a messaging client."
                },
                now
            )
        }
    }

    private fun recordStatus(
        status: EmergencyDeliveryStatus,
        detail: String,
        timestampMs: Long
    ): EmergencyNotificationResult {
        prefs.edit()
            .putString(KEY_LAST_STATUS, status.name)
            .putLong(KEY_LAST_ATTEMPT, timestampMs)
            .commit()
        return EmergencyNotificationResult(status, detail, timestampMs)
    }

    companion object {
        private const val PREFS_FILE = "sentinel_emergency_contact"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_RECIPIENT = "recipient"
        private const val KEY_MESSAGE = "message"
        private const val KEY_LAST_STATUS = "last_status"
        private const val KEY_LAST_ATTEMPT = "last_attempt_ms"

        fun honestDisclaimer(isRussian: Boolean): String = if (isRussian) {
            "По вашему явному согласию Sentinel подготовит сообщение заранее выбранному контакту через системное приложение (без разрешения SEND_SMS). Скрытая или гарантированная доставка невозможна."
        } else {
            "With your explicit opt-in, Sentinel prepares a message to your preconfigured contact via the system messaging app (no SEND_SMS permission). Silent or guaranteed delivery cannot be promised."
        }

        private fun defaultNetworkAvailable(context: Context): Boolean {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(active) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        }

        private fun defaultIntentDispatch(context: Context, recipient: String, message: String): Boolean {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(recipient)}")).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.applicationContext.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }
}
