# libxposed API 102 —— 模块混淆规则
# 保留模块入口类及其构造方法，避免被 R8 移除或重命名

# 保留所有继承 XposedModule 的入口类的 public 构造（框架通过反射实例化）
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>(...);
}

# libxposed 注解不产生警告
-dontwarn io.github.libxposed.annotation.**

# 若入口类被混淆，自动重写 java_init.list 中的类名
-adaptresourcefilecontents META-INF/xposed/java_init.list

# ------------------------------------------------------------------
# v247：hidden-api 里按 AOSP 源码移植的返回桌面动画
# （AospBackToHomeAnimation / AospCrossActivityBackAnimation）
# 只依赖 SystemUI 运行时才存在的 Shell / hidden 类，编译期用 Robolectric
# 的 android-all 与 :shell-stubs 供给 —— 进 R8 后自然全是 "missing class"。
# 这些类在 SystemUI 进程里**一定存在**，绝不能注入，只需静音告警。
# ------------------------------------------------------------------
-dontwarn android.view.IRemoteAnimationRunner$Default
-dontwarn android.view.**
-dontwarn android.window.**
-dontwarn android.os.**
-dontwarn android.app.**
-dontwarn com.android.internal.policy.ScreenDecorationsUtils
-dontwarn com.android.internal.policy.SystemBarUtils
-dontwarn com.android.internal.jank.**
-dontwarn com.android.internal.protolog.**
-dontwarn com.android.internal.dynamicanimation.**
-dontwarn com.android.wm.shell.**

# 移植动画的类名/成员名要保持原样：模块用反射取它们，且它们在
# SystemUI 进程里要能被 ART 正常解析。
-keep class com.nevkythera.cse.back.** { *; }

# ------------------------------------------------------------------
# v518：COUI 17 组件库。COUITheme 的 CompositionLocal / 反射取色、
# 以及 monochrome 图标查表依赖类名与部分成员名，R8 不得裁剪/混淆。
# ------------------------------------------------------------------
-keep class io.github.suqi8.coui.** { *; }
-dontwarn io.github.suqi8.coui.**
