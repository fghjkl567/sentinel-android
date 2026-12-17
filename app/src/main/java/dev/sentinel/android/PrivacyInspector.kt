package dev.sentinel.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

object PrivacyInspector {
    data class Entry(val permission: String, val label: String, val requested: Boolean, val granted: Boolean)

    fun snapshot(context: Context): List<Entry> {
        val requested = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions.orEmpty().toSet()
        }.getOrDefault(emptySet())

        return listOf(
            Entry(Manifest.permission.RECORD_AUDIO, UiText.get(context, "Микрофон", "Microphone"), Manifest.permission.RECORD_AUDIO in requested,
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED),
            Entry(Manifest.permission.INTERNET, UiText.get(context, "Доступ к интернету", "Internet access"), Manifest.permission.INTERNET in requested,
                ContextCompat.checkSelfPermission(context, Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED),
            Entry(Manifest.permission.ACCESS_COARSE_LOCATION, UiText.get(context, "Приблизительное местоположение", "Approximate location"), Manifest.permission.ACCESS_COARSE_LOCATION in requested,
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED),
            Entry(Manifest.permission.ACCESS_FINE_LOCATION, UiText.get(context, "Точное местоположение (для cell metadata)", "Precise location (for cell metadata)"), Manifest.permission.ACCESS_FINE_LOCATION in requested,
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED),
            Entry(Manifest.permission.CAMERA, UiText.get(context, "Камера", "Camera"), Manifest.permission.CAMERA in requested,
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED),
            Entry(Manifest.permission.READ_CONTACTS, UiText.get(context, "Контакты", "Contacts"), Manifest.permission.READ_CONTACTS in requested,
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED),
            Entry(Manifest.permission.READ_CALL_LOG, UiText.get(context, "Журнал звонков", "Call log"), Manifest.permission.READ_CALL_LOG in requested,
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED),
            Entry(Manifest.permission.READ_SMS, UiText.get(context, "SMS", "SMS"), Manifest.permission.READ_SMS in requested,
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED),
            Entry(Manifest.permission.READ_PHONE_STATE, UiText.get(context, "Состояние телефона", "Phone state"), Manifest.permission.READ_PHONE_STATE in requested,
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED)
        )
    }
}
