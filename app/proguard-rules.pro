-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-dontwarn org.bouncycastle.jsse.BCSSLParameters
-dontwarn org.bouncycastle.jsse.BCSSLSocket
-dontwarn org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
-dontwarn org.conscrypt.Conscrypt$Version
-dontwarn org.conscrypt.Conscrypt
-dontwarn org.conscrypt.ConscryptHostnameVerifier
-dontwarn org.openjsse.javax.net.ssl.SSLParameters
-dontwarn org.openjsse.javax.net.ssl.SSLSocket
-dontwarn org.openjsse.net.ssl.OpenJSSE
-dontwarn org.slf4j.impl.StaticLoggerBinder

# NewPipeExtractor / Mozilla Rhino
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
-dontwarn org.jsoup.**
-dontwarn com.grack.nanojson.**
-dontwarn javax.annotation.**
-dontwarn javax.naming.**
-dontwarn javax.script.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# kathttp3 (HTTP/3 JNI & DNS callbacks; absent in standard flavor)
-dontwarn dev.kathttp3.**
-keepclassmembers class dev.kathttp3.internal.NativeBridge { native <methods>; }
-keep class dev.kathttp3.internal.NativeCallback { *; }
-keep interface dev.kathttp3.DnsResolver { *; }
-keep class dev.kathttp3.ResolvedAddress { *; }

# WebView @JavascriptInterface callbacks (R8 full mode)
-keepattributes JavascriptInterface
-keepclassmembers class it.vfsfitvnm.vimusic.extractor.NewPipePoTokenProvider** {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class it.vfsfitvnm.vimusic.extractor.WebViewPoTokenGenerator {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Media3, OkHttp, and Coil 3 (R8 full mode)
-dontwarn androidx.media3.**
-keepclassmembers class * extends androidx.media3.common.Player$Listener { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn coil3.**
-keep class * extends coil3.target.GenericViewTarget { *; }
-keep interface it.vfsfitvnm.vimusic.Database { *; }
