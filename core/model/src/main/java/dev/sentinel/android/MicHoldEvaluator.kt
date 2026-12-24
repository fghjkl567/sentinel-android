package dev.sentinel.android

enum class MicHoldCapability {
    EXCLUSIVE_LEGACY,
    CONCURRENT_CAPTURE_LIMITATION
}

data class MicHoldAssessment(
    val sdkInt: Int,
    val capability: MicHoldCapability,
    val supportsSystemMicSwitch: Boolean
) {
    fun summary(isRussian: Boolean): String = when (capability) {
        MicHoldCapability.EXCLUSIVE_LEGACY -> if (isRussian) {
            "Android $sdkInt (< 10): активный AudioRecord обычно занимает микрофон монопольно для обычных приложений."
        } else {
            "Android API $sdkInt (< 10): an active AudioRecord usually holds the microphone exclusively against ordinary apps."
        }
        MicHoldCapability.CONCURRENT_CAPTURE_LIMITATION -> if (isRussian) {
            "Android API $sdkInt (10+): система допускает совместный захват аудио для привилегированных и активных приложений. Удержание не гарантирует полную блокировку; используйте системный переключатель микрофона (Android 12+) или аппаратную заглушку."
        } else {
            "Android API $sdkInt (10+): Android allows concurrent audio capture for privileged, assistant, and active foreground apps. Software hold cannot guarantee full blocking; prefer the OS Microphone toggle (Android 12+) or a hardware plug."
        }
    }
}

object MicHoldEvaluator {
    const val ANDROID_10_API = 29
    const val ANDROID_12_API = 31

    fun evaluate(sdkInt: Int): MicHoldAssessment = MicHoldAssessment(
        sdkInt = sdkInt,
        capability = if (sdkInt < ANDROID_10_API) {
            MicHoldCapability.EXCLUSIVE_LEGACY
        } else {
            MicHoldCapability.CONCURRENT_CAPTURE_LIMITATION
        },
        supportsSystemMicSwitch = sdkInt >= ANDROID_12_API
    )
}
