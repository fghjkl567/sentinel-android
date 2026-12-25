package dev.sentinel.android

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * Optional Android Device Administrator receiver used exclusively when the user explicitly
 * opts in to full device factory reset on Duress PIN entry. Disabled until explicitly activated
 * by the user through Android's system Device Admin confirmation screen.
 */
class SentinelDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        DeviceWipeCoordinator(context).disableFactoryResetOnAdminRevoked()
    }
}
