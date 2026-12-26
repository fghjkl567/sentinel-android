package dev.sentinel.android

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Local offline inspector for actually GRANTED sensitive permissions of installed apps,
 * plus local trusted-package allowlist and Android Privacy Dashboard / App Settings shortcuts.
 */
internal object AppPermissionAuditInspector {
    private const val PREFS_FILE = "sentinel_app_audit_trust"
    private const val KEY_TRUSTED = "trusted_packages"

    fun loadTrusted(context: Context): Set<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_TRUSTED, emptySet())?.toSet() ?: emptySet()
    }

    fun trustPackage(context: Context, packageName: String): Set<String> {
        val next = loadTrusted(context) + packageName
        context.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_TRUSTED, next)
            .apply()
        return next
    }

    fun clearTrusted(context: Context): Set<String> {
        context.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_TRUSTED)
            .apply()
        return emptySet()
    }

    fun inspect(
        context: Context,
        includeSystemApps: Boolean = false,
        isRussian: Boolean = UiText.isRussian(context)
    ): AppPermissionAuditReport {
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val trusted = loadTrusted(appContext)

        val candidatePackages = linkedSetOf<String>()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
        }.getOrDefault(emptyList())
        for (ri in resolved) {
            ri.activityInfo?.packageName?.let { candidatePackages += it }
        }

        if (includeSystemApps) {
            val installed = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
                }
            }.getOrDefault(emptyList())
            for (pkg in installed) {
                candidatePackages += pkg.packageName
            }
        }

        val items = mutableListOf<InstalledAppPermissionInfo>()
        for (pkgName in candidatePackages) {
            val info = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkgName, PackageManager.GET_PERMISSIONS)
                }
            }.getOrNull() ?: continue

            val appInfo = info.applicationInfo ?: continue
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkgName)
            val req = info.requestedPermissions ?: emptyArray()
            val flags = info.requestedPermissionsFlags ?: IntArray(0)
            val granted = hashSetOf<String>()
            for (i in req.indices) {
                val isGranted = i < flags.size && (flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                if (isGranted) granted += req[i]
            }
            items += InstalledAppPermissionInfo(
                packageName = pkgName,
                label = label,
                isSystemApp = isSystem,
                grantedPermissions = granted
            )
        }

        return AppPermissionAuditor.evaluate(
            apps = items,
            trustedPackages = trusted,
            includeSystemApps = includeSystemApps,
            isRussian = isRussian
        )
    }

    /**
     * Zero-extra-permission list of launcher-visible installed apps (excluding Sentinel itself)
     * that currently hold a GRANTED RECORD_AUDIO permission.
     */
    fun inspectRecordAudioHolders(context: Context): List<MicCandidateApp> {
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val selfPackage = appContext.packageName
        val trusted = loadTrusted(appContext)
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
        }.getOrDefault(emptyList())

        val seen = hashSetOf<String>()
        val result = mutableListOf<MicCandidateApp>()
        for (ri in resolved) {
            val pkgName = ri.activityInfo?.packageName ?: continue
            if (pkgName == selfPackage || !seen.add(pkgName)) continue
            val info = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkgName, PackageManager.GET_PERMISSIONS)
                }
            }.getOrNull() ?: continue
            val appInfo = info.applicationInfo ?: continue
            val req = info.requestedPermissions ?: emptyArray()
            val flags = info.requestedPermissionsFlags ?: IntArray(0)
            var hasMic = false
            var hasNet = false
            for (i in req.indices) {
                if (i >= flags.size || (flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) == 0) continue
                when (req[i]) {
                    android.Manifest.permission.RECORD_AUDIO -> hasMic = true
                    android.Manifest.permission.INTERNET -> hasNet = true
                }
            }
            if (!hasMic) continue
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkgName)
            result += MicCandidateApp(
                packageName = pkgName,
                label = label,
                hasInternet = hasNet,
                isSystemApp = isSystem,
                isTrusted = pkgName in trusted
            )
        }
        return result
    }

    fun openAppPermissions(context: Context, packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openAppUninstall(context: Context, packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openPrivacyDashboard(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dashboard = Intent("android.intent.action.REVIEW_PERMISSION_USAGE").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(dashboard) }.isSuccess) return
        }
        val privacy = Intent(Settings.ACTION_PRIVACY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(privacy) }.isSuccess) return
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
