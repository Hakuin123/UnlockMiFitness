# 忽略 libxposed 编译期注解告警（运行时无需保留）
-dontwarn io.github.libxposed.annotation.**

# 让 R8 在混淆模块入口类名时同步重写 java_init.list，确保框架反射加载不失效
-adaptresourcefilecontents META-INF/xposed/java_init.list

# libxposed API 102 通过无参构造函数实例化入口类，必须保留其 public <init>()
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

# 防止 R8 将无字段的导航路由单例横向合并为同一个类导致 NavDisplay 路由表冲突
-keep,allowshrinking,allowobfuscation class * implements top.yukonga.miuix.kmp.nav.core.NavKey

