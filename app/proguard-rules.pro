# OkHttp / kotlinx.serialization / Compose / Coil 自带 consumer 规则；
# 此处仅补充 Release 体积与运行期性能安全优化规则。

# 将可混淆类重打包到根包，缩减 DEX 类名字符串池与包元数据并加速类加载
-repackageclasses ''

# Release 裁剪低级别调试日志（保留 w / e 供异常排查）
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# 裁剪 Kotlin 编译期自动插入的参数/返回值/字段非空断言及其参数名字符串，
# 保留单参 checkNotNull(Object)（对应显式 `!!`）与 throwUninitializedPropertyAccessException
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
}
