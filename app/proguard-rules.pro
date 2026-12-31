# Orbis release 混淆 / 保活规则

# Glasmio 液态玻璃框架：含 JNI（libglasmio_liquid_menu_sdf.so）与大量 Compose 反射/运行时路径，
# 整体保活，避免 R8 裁剪后底栏或玻璃渲染异常
-keep class io.github.neoruaa.glasmio.** { *; }
-keep interface io.github.neoruaa.glasmio.** { *; }

# Glasmio 图标库内置的 SF Symbols 解析器（运行时读取 assets/glasmio/sfcompose 字形数据）
-keep class com.nevoit.sfcompose.** { *; }
-keep interface com.nevoit.sfcompose.** { *; }

# 保留注解与泛型签名，Compose / Navigation 运行时依赖
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,Exceptions

# Gson 官方保活规则：R8 会裁掉匿名 TypeToken 子类的泛型签名，导致运行时
# IllegalStateException: TypeToken must be created with a type argument；整包保留 Gson 与带 @SerializedName 的字段
-keep class com.google.gson.** { *; }
-keep,allowobfuscation,allowshrinking class com.google.gson.reflect.TypeToken
-keep,allowobfuscation,allowshrinking class * extends com.google.gson.reflect.TypeToken
-keep class * extends com.google.gson.reflect.TypeToken { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# 影库：Gson 反射序列化的模型 / DataStore 里存的进度、收藏 / Retrofit 接口
-keep class com.wye.orbis.data.video.** { *; }
-keep class com.wye.orbis.OrbisApplication { *; }
-keep class com.wye.orbis.AppContainer { *; }

# 音库：Gson 反射序列化的歌曲/歌单/音源配置与 DataStore 记录
-keep class com.wye.orbis.data.audio.** { *; }
-keep class com.wye.orbis.playback.** { *; }
-keep class com.wye.orbis.ui.audio.** { *; }
# Media3 MediaSessionService 由系统组件反射启动
-keep class com.wye.orbis.playback.MusicService { *; }
-keep class androidx.media3.session.** { *; }
-keep class androidx.media3.common.** { *; }
-dontwarn androidx.media3.**

# ViewModel 由默认 Factory 反射构造
-keep class com.wye.orbis.ui.video.*ViewModel { <init>(...); }

# 影库播放服务 / 外部播放器调起 / 玻璃菜单 / 元数据补全：
# 显式保活，避免 release R8 裁剪后服务启动或菜单反射路径异常（服务在 Manifest 注册，也防止部分 ROM 按名称反射）
-keep class com.wye.orbis.playback.VideoPlaybackService { *; }
-keep class com.wye.orbis.playback.ExternalVideoPlayer { *; }
-keep class com.wye.orbis.ui.components.GlassPopupMenuKt { *; }
-keep class com.wye.orbis.data.video.VideoMetadataEnricher { *; }
-keep class com.wye.orbis.data.video.VideoSourceSearchCache { *; }
-keep class com.wye.orbis.ui.video.VideoDetailViewModel { <init>(...); }

# Retrofit 动态代理
-keep interface com.wye.orbis.data.video.TmdbApi { *; }
-dontwarn okhttp3.**, okio.**, retrofit2.**, org.conscrypt.**, org.bouncycastle.**, org.openjsse.**
-dontwarn javax.annotation.**, kotlinx.coroutines.**


# MeiloX .meisource 插件运行时：QuickJS 沙箱 / AIDL / JNI 网易云壳 / Gson 模型 / SM4
-keep class com.netease.** { *; }
-keep interface com.netease.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
-keep class com.dokar.quickjs.** { *; }
-keep class com.ljyh.mei.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn com.google.common.**
-dontwarn com.google.errorprone.**
-dontwarn org.checkerframework.**
-dontwarn org.jspecify.**
-dontwarn java.awt.**
-keep interface * {
    void success(...);
    void failure(...);
}
