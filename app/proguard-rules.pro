# 无定制规则：OkHttp / kotlinx.serialization 自带 consumer 规则（design.md 约定）

# WebView JS 桥接方法需保留原名与运行时注解（防止 R8 Full Mode 剥离 @JavascriptInterface）
-keepattributes RuntimeVisibleAnnotations
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
