package com.Nevkythera.ColorOSSplashScreenEvolution.util

import android.content.Context
import android.os.Build
import java.util.concurrent.TimeUnit

/**
 * 设备/系统信息读取。
 *
 * 给首页「设备信息」卡片组提供三项补充信息：
 *  - [deviceFingerprint]：设备指纹；
 *  - [systemUiVersion]：SystemUI 版本；
 *  - [colorOsVersion]：ColorOS 版本。
 *
 * 全部同步读取、无副作用，可在组合期一次性取值。
 */
object DeviceInfoReader {

    /** 读不到时的占位符，由界面层替换为本地化文案。 */
    const val UNAVAILABLE = ""

    /** 设备指纹。 */
    fun deviceFingerprint(): String = Build.FINGERPRINT.orEmpty()

    /** SystemUI 版本，取不到返回空串由界面兜底。 */
    fun systemUiVersion(context: Context): String = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager
            .getPackageInfo(SYSTEM_UI_PACKAGE, 0)
            .versionName
            .orEmpty()
    }.getOrDefault("")

    /** ColorOS 版本。 */
    fun colorOsVersion(): String {
        val props = readSystemProperties()
        return parseColorOsVersion(props, Build.DISPLAY.orEmpty())
    }

    /** 版本解析逻辑，供单测覆盖。 */
    internal fun parseColorOsVersion(props: Map<String, String>, buildDisplay: String): String {
        val display = COLOROS_VERSION_KEYS.firstNotNullOfOrNull { key ->
            props[key]?.trim()?.takeIf { it.isNotEmpty() }
        } ?: return FULL_VERSION_REGEX.find(buildDisplay)?.value
            ?: DOTTED_VERSION_REGEX.find(buildDisplay)?.value
            ?: ""

        val major = MAJOR_REGEX.find(display)?.value
        val fullVersion = if (major != null) {
            FULL_VERSION_KEYS.firstNotNullOfOrNull { key ->
                FULL_VERSION_REGEX.find(props[key].orEmpty())?.value
                    ?.takeIf { it.startsWith("$major.") }
            }
        } else null
        return fullVersion
            ?: DOTTED_VERSION_REGEX.find(display)?.value
            ?: display
    }

    /** 批量读取系统属性。 */
    private fun readSystemProperties(): Map<String, String> {
        val props = LinkedHashMap<String, String>()
        runCatching {
            val process = ProcessBuilder("/system/bin/getprop")
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader(Charsets.UTF_8).useLines { it.toList() }
            if (!process.waitFor(GETPROP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
            }
            output.forEach { line ->
                parseGetpropLine(line)?.let { (key, value) ->
                    props.putIfAbsent(key, value)
                }
            }
        }
        (COLOROS_VERSION_KEYS + FULL_VERSION_KEYS).forEach { key ->
            if (props[key].isNullOrBlank()) {
                readSystemProperty(key)?.let { props[key] = it }
            }
        }
        return props
    }

    /** 解析属性行。 */
    private fun parseGetpropLine(line: String): Pair<String, String>? {
        val trimmed = line.trim()
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            val separator = trimmed.indexOf("]: [")
            if (separator > 1) {
                return trimmed.substring(1, separator) to
                    trimmed.substring(separator + 4, trimmed.length - 1)
            }
        }
        val equals = trimmed.indexOf('=')
        if (equals > 0) {
            return trimmed.substring(0, equals) to trimmed.substring(equals + 1)
        }
        return null
    }

    /** 反射读取系统属性。 */
    private fun readSystemProperty(key: String): String? = runCatching {
        Class.forName("android.os.SystemProperties")
            .getMethod("get", String::class.java, String::class.java)
            .invoke(null, key, "") as? String
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private val COLOROS_VERSION_KEYS = listOf(
        "ro.build.version.oplusrom.display",
        "ro.build.version.oplusrom",
        "ro.build.version.opporom.display",
        "ro.build.version.opporom",
    )

    private val FULL_VERSION_KEYS = listOf(
        "ro.build.version.ota",
        "ro.build.display.ota",
        "ro.build.display.id",
        "ro.build.version.incremental",
    )

    private val MAJOR_REGEX = Regex("\\d+")
    private val FULL_VERSION_REGEX = Regex("(?<![\\d.])\\d+\\.\\d+\\.\\d+(?:\\.\\d+)+(?![\\d.])")
    private val DOTTED_VERSION_REGEX = Regex("\\d+(?:\\.\\d+)+")

    private const val GETPROP_TIMEOUT_SECONDS = 2L
    private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
}
