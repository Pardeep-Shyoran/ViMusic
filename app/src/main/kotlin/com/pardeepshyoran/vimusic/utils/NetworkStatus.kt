package com.pardeepshyoran.vimusic.utils

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.pardeepshyoran.vimusic.enums.AudioCodec
import com.pardeepshyoran.vimusic.enums.AudioQuality

object NetworkStatus {
    fun isMeteredOrCellular(context: Context): Boolean {
        val cm = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return true
        return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun isWifiConnected(context: Context): Boolean {
        val cm = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun activeStreamingQuality(preferences: SharedPreferences, context: Context): AudioQuality {
        val key = if (isMeteredOrCellular(context)) mobileAudioQualityKey else wifiAudioQualityKey
        val defaultQuality = if (key == mobileAudioQualityKey) AudioQuality.Medium else AudioQuality.High
        return preferences.getEnum(key, defaultQuality)
    }

    fun downloadQuality(preferences: SharedPreferences): AudioQuality =
        preferences.getEnum(downloadAudioQualityKey, AudioQuality.High)

    fun preferredCodec(preferences: SharedPreferences): AudioCodec =
        preferences.getEnum(preferredAudioCodecKey, AudioCodec.Auto)
}
