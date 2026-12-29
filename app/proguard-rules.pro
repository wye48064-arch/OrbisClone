# Orbis release 混淆 / 保活规则

# Glasmio 液态玻璃框架：含 JNI（libglasmio_liquid_menu_sdf.so）与大量 Compose 反射/运行时路径，
# 整体保活，避免 R8 裁剪后底栏或玻璃渲染异常
-keep class io.github.neoruaa.glasmio.** { *; }
-keep interface io.github.neoruaa.glasmio.** { *; }

# Glasmio 图标库内置的 SF Symbols 解析器（运行时读取 assets/glasmio/sfcompose 字形数据）
-keep class com.nevoit.sfcompose.** { *; }
-keep interface com.nevoit.sfcompose.** { *; }

# 保留注解与泛型签名，Compose / Navigation 运行时依赖
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
