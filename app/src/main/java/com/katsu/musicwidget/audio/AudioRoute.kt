package com.katsu.musicwidget.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.session.MediaController
import android.os.Build

/** Where media audio is currently going, for the tiny output indicator. */
enum class AudioRoute {
    SPEAKER, WIRED, BLUETOOTH, REMOTE;

    companion object {
        private val BT = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        ) + (if (Build.VERSION.SDK_INT >= 31) setOf(AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER) else emptySet()) +
            (if (Build.VERSION.SDK_INT >= 33) setOf(AudioDeviceInfo.TYPE_BLE_BROADCAST) else emptySet())
        private val WIRED_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_LINE_ANALOG,
        )

        fun current(context: Context, controller: MediaController?): AudioRoute {
            if (controller?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) return REMOTE
            val am = context.getSystemService(AudioManager::class.java) ?: return SPEAKER
            val types: List<Int> = if (Build.VERSION.SDK_INT >= 33) {
                // The device media is actually routed to right now.
                val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
                am.getAudioDevicesForAttributes(attrs).map { it.type }
            } else {
                // Older APIs only list connected outputs; media follows headsets when present.
                am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
            }
            return when {
                types.any { it in BT } -> BLUETOOTH
                types.any { it in WIRED_TYPES } -> WIRED
                else -> SPEAKER
            }
        }
    }
}
