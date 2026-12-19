package com.Nevkythera.ColorOSSplashScreenEvolution.util

import org.junit.Assert.assertEquals
import org.junit.Test

/** [DeviceInfoReader.parseColorOsVersion] 的 JVM 单测。 */
class DeviceInfoReaderTest {

    @Test
    fun `display 给主版本 ota 给完整版本`() {
        val props = mapOf(
            "ro.build.version.oplusrom.display" to "ColorOS 17.0",
            "ro.build.version.ota" to "17.6.4.1000",
        )
        assertEquals("17.6.4.1000", DeviceInfoReader.parseColorOsVersion(props, ""))
    }

    @Test
    fun `opporom 兼容键与 display id 兜底`() {
        val props = mapOf(
            "ro.build.version.opporom" to "V17.0.0",
            "ro.build.display.id" to "17.6.4",
        )
        // 三段构建号不满足完整版本号规则，退回 display 属性里的点分版本。
        assertEquals("17.0.0", DeviceInfoReader.parseColorOsVersion(props, ""))
    }

    @Test
    fun `主版本不匹配时采用 display 版本`() {
        val props = mapOf(
            "ro.build.version.oplusrom.display" to "ColorOS 17.0",
            "ro.build.version.ota" to "16.1.0.200",
        )
        assertEquals("17.0", DeviceInfoReader.parseColorOsVersion(props, ""))
    }

    @Test
    fun `无版本属性时从构建号提取`() {
        assertEquals(
            "17.6.4.1000",
            DeviceInfoReader.parseColorOsVersion(emptyMap(), "PJF110_17.6.4.1000_CN"),
        )
    }
}
