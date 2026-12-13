package com.friday.tutor.live

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

enum class AudioRoute(val label: String, val icon: String) {
    BLUETOOTH("Bluetooth", "🎧"), WIRED("Headset", "🎧"), SPEAKER("Speaker", "🔊"), EARPIECE("Phone", "📱")
}

/** Detects audio outputs and switches between Bluetooth, wired headset, loudspeaker and earpiece. */
class AudioRouter(private val am: AudioManager, private val onChange: (List<AudioRoute>, AudioRoute) -> Unit) {
    private var oldMode = AudioManager.MODE_NORMAL
    var current: AudioRoute = AudioRoute.SPEAKER
        private set
    private var userChose = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh(auto = !userChose || addedDevices.orEmpty().any { isBt(it) })
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh(auto = true)
    }

    private fun isBt(d: AudioDeviceInfo) = d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
        (Build.VERSION.SDK_INT >= 31 && (d.type == AudioDeviceInfo.TYPE_BLE_HEADSET))

    private fun isWired(d: AudioDeviceInfo) = d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
        d.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || d.type == AudioDeviceInfo.TYPE_USB_HEADSET

    fun available(): List<AudioRoute> {
        val devices: List<AudioDeviceInfo> = if (Build.VERSION.SDK_INT >= 31) am.availableCommunicationDevices
        else am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        val list = mutableListOf<AudioRoute>()
        if (devices.any { isBt(it) || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }) list.add(AudioRoute.BLUETOOTH)
        if (devices.any { isWired(it) }) list.add(AudioRoute.WIRED)
        list.add(AudioRoute.SPEAKER)
        if (am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE } ||
            Build.VERSION.SDK_INT < 31) list.add(AudioRoute.EARPIECE)
        return list.distinct()
    }

    fun start() {
        try {
            oldMode = am.mode
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            am.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        } catch (_: Exception) {}
        refresh(auto = true)
    }

    private fun refresh(auto: Boolean) {
        val routes = available()
        if (auto) {
            val best = when {
                AudioRoute.BLUETOOTH in routes -> AudioRoute.BLUETOOTH
                AudioRoute.WIRED in routes -> AudioRoute.WIRED
                current in routes && userChose -> current
                else -> AudioRoute.SPEAKER
            }
            apply(best)
        } else if (current !in routes) apply(AudioRoute.SPEAKER)
        onChange(routes, current)
    }

    /** User picked a route in the call screen. */
    fun select(r: AudioRoute) {
        userChose = true
        apply(r)
        onChange(available(), current)
    }

    @Suppress("DEPRECATION")
    private fun apply(r: AudioRoute) {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                val d = am.availableCommunicationDevices.firstOrNull { dev ->
                    when (r) {
                        AudioRoute.BLUETOOTH -> isBt(dev)
                        AudioRoute.WIRED -> isWired(dev)
                        AudioRoute.SPEAKER -> dev.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        AudioRoute.EARPIECE -> dev.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                }
                if (d != null && am.setCommunicationDevice(d)) current = r
                else if (r == AudioRoute.SPEAKER) current = r
            } else {
                when (r) {
                    AudioRoute.BLUETOOTH -> {
                        am.isSpeakerphoneOn = false
                        am.startBluetoothSco(); am.isBluetoothScoOn = true
                    }
                    AudioRoute.SPEAKER -> {
                        if (am.isBluetoothScoOn) { am.stopBluetoothSco(); am.isBluetoothScoOn = false }
                        am.isSpeakerphoneOn = true
                    }
                    AudioRoute.EARPIECE, AudioRoute.WIRED -> {
                        if (am.isBluetoothScoOn) { am.stopBluetoothSco(); am.isBluetoothScoOn = false }
                        am.isSpeakerphoneOn = false
                    }
                }
                current = r
            }
        } catch (_: Exception) {}
    }

    /** Re-applies the route (e.g. after a phone call took over audio). */
    fun reapply() {
        try { am.mode = AudioManager.MODE_IN_COMMUNICATION } catch (_: Exception) {}
        apply(current)
    }

    @Suppress("DEPRECATION")
    fun stop() {
        try { am.unregisterAudioDeviceCallback(callback) } catch (_: Exception) {}
        try {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else {
                if (am.isBluetoothScoOn) { am.stopBluetoothSco(); am.isBluetoothScoOn = false }
                am.isSpeakerphoneOn = false
            }
            am.mode = oldMode
        } catch (_: Exception) {}
    }
}
