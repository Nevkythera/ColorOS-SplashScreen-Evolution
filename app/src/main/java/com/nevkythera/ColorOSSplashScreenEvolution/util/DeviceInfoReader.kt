package com.Nevkythera.ColorOSSplashScreenEvolution.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * 设备/系统信息读取。
 *
 * 给首页「设备信息」卡片组提供三项补充信息：
 *  - [deviceFingerprint]：设备指纹，直接读 [Build.FINGERPRINT]（等价于 `getprop ro.build.fingerprint`）。
 *  - [systemUiVersion]：SystemUI 版本，读 `com.android.systemui` 包的 versionName。
 *  - [colorOsVersion]：ColorOS 版本，按优先级读 OPlus/OPPO 的系统属性。
 *
 * 全部同步读取、无副作用，可在组合期一次性取值（与页内 androidVersion / deviceModel 一致）。
 * 系统属性走反射 `android.os.SystemProperties.get`，与参考项目 ONextBox 的做法一致：
 * 该 API 属于隐藏 API，但普通应用进程可直接反射调用（非 LSPosed 进程）。
 */
object DeviceInfoReader {

    /** 读不到时的占位符，由界面层替换为本地化文案。 */
    const val UNAVAILABLE = ""

    /** 设备指纹：Build.FINGERPRINT 即 `ro.build.fingerprint`。 */
    fun deviceFingerprint(): String = Build.FINGERPRINT.orEmpty()

    /**
     * SystemUI 版本：查 `com.android.systemui` 的 versionName。
     *
     * ColorOS / OxygenOS 的 SystemUI 版本号（如 `17.6.4`）就在这个包的 versionName 上；
     * 系统签名应用对普通应用可见，无需 root。取不到返回空串由界面兜底。
     */
    fun systemUiVersion(context: Context): String = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager
            .getPackageInfo(SYSTEM_UI_PACKAGE, 0)
            .versionName
            .orEmpty()
    }.getOrDefault("")

    /**
     * ColorOS 版本：按优先级读 OPlus/OPPO 系统属性。
     *
     * - `ro.build.version.oplusrom.display`：display 版（如 `ColorOS 17.0`），最直观，优先；
     * - `ro.build.version.oplusrom`：完整版（如 `17.0.0.0`）；
     * - `ro.build.version.opporom`：老机型 / 国际版兼容键。
     *
     * 三键都取不到时回退到 [Build.DISPLAY]（构建号，至少能反映当前固件）。
     */
    fun colorOsVersion(): String {
        val keys = listOf(
            "ro.build.version.oplusrom.display",
            "ro.build.version.oplusrom",
            "ro.build.version.opporom",
        )
        return keys.firstNotNullOfOrNull(::readSystemProperty)
            ?: Build.DISPLAY.orEmpty()
    }

    /** 反射读取 android.os.SystemProperties.get(key, "")。 */
    private fun readSystemProperty(key: String): String? = runCatching {
        Class.forName("android.os.SystemProperties")
            .getMethod("get", String::class.java, String::class.java)
            .invoke(null, key, "") as? String
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
}
