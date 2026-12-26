package tr.yasliasistan.app.voice

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Our voice goes to the user's ears only, not into the room (and so not into the microphone). */
internal class Headphones(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    fun connected(): Boolean = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty().any { it.type in PRIVATE }

    private companion object {
        // BLE headset (26) is a constant of Android 12.
        val PRIVATE = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, 26,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        )
    }
}
