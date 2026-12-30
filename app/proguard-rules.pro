# Gson 反射用到的 data class 字段
-keep class com.live2d.sdk.cubism.core.** { *; }
-keep class com.molidx.shared.** { *; }
-keep class com.molidx.data.** { *; }

# Compose 运行时需要保留 @Composable 及 Stability 元数据
-keep class androidx.compose.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature, RuntimeVisibleAnnotations
-dontwarn androidx.compose.**

# ML Kit 中文 OCR 模型与原生桥接
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# 保留 Manifest 组件
-keep class com.molidx.MainApp { *; }
-keep class com.molidx.MainActivity { *; }
-keep class com.molidx.capture.CapturePermissionActivity { *; }
-keep class com.molidx.overlay.ClipboardCaptureActivity { *; }
-keep class com.molidx.overlay.JasmineOverlayService { *; }
-keep class com.molidx.capture.CaptureService { *; }
-keep class com.molidx.a11y.MolidxAccessibilityService { *; }

# 协程
-dontwarn kotlinx.coroutines.**
