package com.pardeepshyoran.innertube.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class Context(
    val client: Client,
    val thirdParty: ThirdParty? = null,
) {
    @Serializable
    data class Client(
        val clientName: String,
        val clientVersion: String,
        val platform: String,
        val hl: String = "en",
        val gl: String = "US",
        val visitorData: String? = null,
        val androidSdkVersion: Int? = null,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null,
        val userAgent: String? = null,
        @Transient val clientId: Int? = null,
        @Transient val apiFormatVersion: Int? = null,
    ) {
        val isMusicClient: Boolean
            get() = clientName in MUSIC_CLIENT_NAMES
    }

    @Serializable
    data class ThirdParty(
        val embedUrl: String,
    )

    val isMusicClient: Boolean
        get() = client.isMusicClient

    fun withVisitorData(visitorData: String?): Context =
        if (visitorData.isNullOrBlank()) this else copy(client = client.copy(visitorData = visitorData))

    companion object {
        val MUSIC_CLIENT_NAMES = setOf("ANDROID_MUSIC", "WEB_REMIX")

        val DefaultWeb = Context(
            client = Client(
                clientName = "WEB_REMIX",
                clientVersion = "1.20250101.01.00",
                platform = "DESKTOP",
                userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                clientId = 67,
            )
        )

        val DefaultAndroidVR = Context(
            client = Client(
                clientName = "ANDROID_VR",
                clientVersion = "1.60.19",
                platform = "MOBILE",
                androidSdkVersion = 32,
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "12L",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                clientId = 28,
            )
        )

        val DefaultIOS = Context(
            client = Client(
                clientName = "IOS",
                clientVersion = "20.10.4",
                platform = "MOBILE",
                deviceMake = "Apple",
                deviceModel = "iPhone16,2",
                osName = "iPhone",
                osVersion = "18.3.2.22D82",
                userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                clientId = 5,
                apiFormatVersion = 2,
            )
        )

        val DefaultAndroid = Context(
            client = Client(
                clientName = "ANDROID_MUSIC",
                clientVersion = "7.29.52",
                platform = "MOBILE",
                androidSdkVersion = 34,
                osName = "Android",
                osVersion = "14",
                userAgent = "com.google.android.apps.youtube.music/7.29.52 (Linux; U; Android 14) gzip",
                clientId = 21,
            )
        )

        val DefaultAgeRestrictionBypass = Context(
            client = Client(
                clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                clientVersion = "2.0",
                platform = "TV",
                userAgent = "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/94.0.4606.31 TV Safari/537.36",
                clientId = 85,
            )
        )
    }
}
