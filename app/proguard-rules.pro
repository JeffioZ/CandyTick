# 无定制规则：OkHttp / kotlinx.serialization 自带 consumer 规则（design.md 约定）

# WebView JS 桥接方法需保留原名供页面脚本调用
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
