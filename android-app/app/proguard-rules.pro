# Retrofit + Gson：DTO 字段靠反射序列化，不能混淆
-keep class com.zzzsweet.android.core.network.dto.** { *; }
-keepattributes Signature, *Annotation*

# Retrofit
-keepattributes Exceptions
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.*

# Gson TypeToken
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# CameraX（应用内相机）：release R8 + shrinkResources 下避免反射/ServiceLoader
# （Camera2Config / MetadataHolderService 等）被裁剪导致预览黑屏。
-keep class androidx.camera.** { *; }
-keep interface androidx.camera.** { *; }
-dontwarn androidx.camera.**

# Coil（图片加载/缩略图）：通常自带 consumer rules，这里加保险
-keep class coil.** { *; }
-dontwarn coil.**

# OkHttp / Okio（API 与 Coil 图片下载共用）
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
