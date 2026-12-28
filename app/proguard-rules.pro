#############################################
# General / Debugging
#############################################

#-keepattributes SourceFile,LineNumberTable
#-renamesourcefileattribute SourceFile

-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-dontobfuscate


#############################################
# Kotlin / Coroutines / Serialization
#############################################

-keep class kotlin.** { *; }
-dontwarn kotlin.**

-keep class kotlinx.** { *; }

# Serializable Companion handling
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

-keep class kotlinx.serialization.** { *; }
-keep interface kotlinx.serialization.internal.GeneratedSerializer { *; }
-keepclassmembers class * implements kotlinx.serialization.internal.GeneratedSerializer {
	*** typeParametersSerializers(...);
	*** childSerializers(...);
}
-keepclassmembers interface kotlinx.serialization.internal.GeneratedSerializer {
	*** typeParametersSerializers(...);
	*** childSerializers(...);
}
            
#############################################
# Core App / Extensions
#############################################

-keep class ani.dantotsu.** { *; }
-keep class ani.dantotsu.download.DownloadsManager { *; }

-keep class eu.kanade.** { *; }
-keep class uy.kohesive.injekt.** { *; }

-keepclassmembers class uy.kohesive.injekt.api.FullTypeReference {
    <init>(...);
}

# Keep NanoHTTPD for anime extensions and local proxy servers
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**
-keep class org.nanohttpd.** { *; }
-dontwarn org.nanohttpd.**

#############################################
# Firebase
#############################################

-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**

#############################################
# Networking (OkHttp + Okio)
#############################################

-keep class okhttp3.** { *; }
-dontwarn okhttp3.**

-keep class okio.** { *; }
-dontwarn okio.**

-keep class com.squareup.zstd.** { *; }
-dontwarn com.squareup.zstd.**


#############################################
# Android / Jetpack
#############################################

-keep class androidx.preference.** { *; }

# WorkManager database
-keep class androidx.work.impl.WorkDatabase_Impl { *; }


#############################################
# Gson / JSON / HTML Parsing
#############################################

-keep class com.google.gson.** { *; }
-keep class com.google.gson.reflect.TypeToken { *; }

-keep class org.jsoup.** { *; }
-keepclassmembers class org.jsoup.nodes.Document { *; }

-dontwarn org.json.**
-keep class org.json.** { *; }


#############################################
# QuickJS / Native / Unsafe
#############################################

-keep,allowoptimization class app.cash.quickjs.** { public protected *; }

-keep class rx.internal.util.unsafe.** { *; }

-dontwarn sun.misc.Unsafe
-dontwarn org.graalvm.nativeimage.**
-dontwarn com.oracle.svm.core.annotate.**



# Keep RxJava unsafe internals
-keep class rx.internal.util.unsafe.** { *; }

# Keep fields (VERY IMPORTANT)
-keepclassmembers class rx.internal.util.unsafe.** {
    long producerIndex;
    long consumerIndex;
}

# Keep all rx internal operators (safe side)
-keep class rx.internal.** { *; }

# Prevent stripping Unsafe usage
-dontwarn sun.misc.Unsafe

#############################################
# Charts (AAChart)
#############################################

-keep class com.github.aachartmodel.** { *; }
-dontwarn com.github.aachartmodel.**

#############################################
# libtorrent4j
#############################################
-keep class org.libtorrent4j.swig.** { *; }

#############################################
# MPV Player (io.github.animiruorg:mpv-android-lib)
#############################################
-keep class is.xyz.mpv.** { *; }
-dontwarn is.xyz.mpv.**

#############################################
# FFmpegKit (com.arthenica.ffmpegkit)
#############################################
-keep class com.arthenica.ffmpegkit.** { *; }
-dontwarn com.arthenica.ffmpegkit.**

#############################################
# WebGPU Viewer (ca.mpreg:webgpuviewer)
#############################################
-keep class ca.mpreg.webgpuviewer.** { *; }
-dontwarn ca.mpreg.webgpuviewer.**

#############################################
# ML Kit Text Recognition
#############################################
-keep class com.google.mlkit.vision.** { *; }
-dontwarn com.google.mlkit.vision.**
-keep class com.google.android.gms.internal.mlkit_vision_text** { *; }
-dontwarn com.google.android.gms.internal.mlkit_vision_text**

#############################################
# MPD Parser (io.lindstrom:mpd-parser / Woodstox)
#############################################
-keep class io.lindstrom.mpd.** { *; }
-keep class com.ctc.wstx.stax.** { *; }
-keep class org.codehaus.stax2.** { *; }
-keep class javax.xml.stream.** { *; }
-dontwarn aQute.bnd.annotation.**
-dontwarn com.ctc.wstx.shaded.msv_core.driver.textui.Driver
-dontwarn org.osgi.framework.**

#############################################
# Extension Library & Chapter Music Models (Kotlin Serialization / NanoHTTPD)
#############################################
-keep class ani.dantotsu.download.manga.DownloadedMusic** { *; }
-keep class eu.kanade.tachiyomi.animesource.model.MPVStreamable { public protected *; }
-keep class ani.dantotsu.connections.extensions.** { *; }
-keepclassmembers class ani.dantotsu.connections.extensions.** { *; }

