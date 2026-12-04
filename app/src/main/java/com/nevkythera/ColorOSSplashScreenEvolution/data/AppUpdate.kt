package com.Nevkythera.ColorOSSplashScreenEvolution.data

import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * GitHub 正式版更新检测（v538 起）。
 *
 * 参考 NevBuddy-wear 的精简范式：**零第三方网络/JSON 依赖**
 * （[HttpURLConnection] + [org.json]），只走 GitHub 公开 API，前台/下载均在调用方的 IO 协程。
 *
 * ## 发布契约（与 GitHub Releases 一一对应）
 * - 仓库固定 [UPDATE_REPOSITORY]；
 * - 正式版 tag 用**纯 versionCode**：`537`、`538` …（不带 v 前缀；
 *   CSE 的 versionName 长期是 2.2.14，只有 versionCode 才是真实迭代号）；
 * - asset 文件名固定 `CSE-<versionCode>-release.apk`，例如 `CSE-538-release.apk`；
 * - asset 的 `browser_download_url` 必须属于本仓库 releases/download 路径；
 * - asset 需带 GitHub 自带 `digest`（`sha256:` 前缀），作为下载完整性校验基准。
 *
 * ## 安全链
 * 1. URL 归属校验（防跨仓库劫持）；
 * 2. digest 格式 + 大小区间校验；
 * 3. 下载流式 SHA-256 + size 双重校验，写 `.part` 临时文件，成功后原子替换；
 * 4. 安装前的包名 / versionCode / 签名证书比对见 `UpdateDialog`。
 *
 * 真正防侧载劫持的信任根是**安装时的签名证书比对**，GitHub digest 只是完整性辅助。
 */
internal object AppUpdate {
    private const val TAG = "CSE.AppUpdate"

    /** GitHub 仓库 owner/repo。 */
    private const val UPDATE_REPOSITORY = "Nevkythera/ColorOS-SplashScreen-Evolution"

    /** 正式版 API：GitHub 语义天然排除 prerelease / draft。 */
    private const val API_LATEST =
        "https://api.github.com/repos/$UPDATE_REPOSITORY/releases/latest"

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val BUFFER_SIZE = 32 * 1024
    private const val PROGRESS_STEP = 64 * 1024L

    /** asset 最大 100MB，最小 1B。 */
    private const val MAX_SIZE = 100L * 1024 * 1024

    private val sha256Pattern = Regex("[0-9a-f]{64}")

    /**
     * 远端 versionCode 是否高于本地。非纯数字 tag 一律视为「非更新」，
     * 兼容仓库里遗留的 `v2.0.1` / `main` 等旧 tag（它们不会被误报为新版本）。
     */
    internal fun isNewer(remote: String, current: Long): Boolean {
        val code = remote.trim().removePrefix("v").toLongOrNull() ?: return false
        return code > current
    }

    /**
     * 查询正式版。返回 null 表示「无可用更新」（含网络以外的所有解析失败）。
     *
     * @param currentCode 本模块 versionCode
     * @throws Exception 网络错误 / HTTP 非 200 / 发布信息不合法（由调用方映射为文案）
     */
    internal fun latest(currentCode: Long): AppRelease? {
        val raw = fetch(API_LATEST, currentCode)
        return parse(raw, currentCode)
    }

    private fun fetch(url: String, currentCode: Long): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "CSE/$currentCode")
            when (val code = conn.responseCode) {
                200 -> return conn.inputStream.bufferedReader().use { it.readText() }
                404 -> throw IllegalStateException("更新源尚未发布正式版")
                else -> throw IllegalStateException("检测更新失败：HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * 解析 GitHub Release JSON。tag 必须是纯 versionCode；asset 名固定
     * `CSE-<tag>-release.apk`。返回 null 表示「无新版本」。
     */
    internal fun parse(raw: String, currentCode: Long): AppRelease? {
        val root = JSONObject(raw)
        if (root.optBoolean("draft") || root.optBoolean("prerelease")) return null

        val tag = root.optString("tag_name").trim()
        if (!isNewer(tag, currentCode)) return null

        val assetName = "CSE-${tag.removePrefix("v")}-release.apk"
        val assets = root.optJSONArray("assets") ?: return null
        val asset = (0 until assets.length())
            .map { assets.optJSONObject(it) }
            .firstOrNull { it?.optString("name") == assetName }
            ?: throw IllegalStateException("新版本尚未上传正式版安装包")

        val url = asset.optString("browser_download_url")
        check(url.startsWith("https://github.com/$UPDATE_REPOSITORY/releases/download/")) {
            "更新地址不属于项目仓库"
        }

        val digest = asset.optString("digest")
            .removePrefix("sha256:")
            .lowercase()
        check(sha256Pattern.matches(digest)) { "更新包缺少 SHA-256 校验信息" }

        val size = asset.optLong("size")
        check(size in 1..MAX_SIZE) { "更新包大小异常" }

        val versionName = root.optString("name").ifBlank { tag }
        val notes = root.optString("body").ifBlank { "此版本未提供更新说明" }
        return AppRelease(tag.removePrefix("v"), versionName, notes, url, size, digest)
    }

    /**
     * 下载安装包到 [target]（通常是 filesDir/updates/ 下）。
     *
     * - 写 `<target>.part` 临时文件，成功后 [java.nio.file.Files.move] 原子替换；
     * - 每 [PROGRESS_STEP] 回调一次已下载字节数；
     * - 每轮 [checkActive] 检查协程活跃，取消时不残留半成品；
     * - size / SHA-256 双重校验，失败抛异常且保留原有 target 不被破坏。
     */
    internal fun download(
        release: AppRelease,
        target: File,
        progress: (Long) -> Unit,
        checkActive: () -> Unit,
    ): File {
        val part = File(target.parentFile, "${target.name}.part")
        val conn = URL(release.url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", "CSE/download")
            check(conn.responseCode == 200) { "下载失败：HTTP ${conn.responseCode}" }

            part.parentFile?.mkdirs()
            val hash = MessageDigest.getInstance("SHA-256")
            var count = 0L
            var next = PROGRESS_STEP
            FileOutputStream(part).use { out ->
                conn.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        checkActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        count += read
                        check(count <= release.size) { "安装包大小与发布信息不符" }
                        hash.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                        if (count >= next) {
                            progress(count)
                            next = count + PROGRESS_STEP
                        }
                    }
                }
            }
            check(count == release.size) { "安装包下载不完整，请重试" }
            val actual = hash.digest().joinToString("") { "%02x".format(it) }
            check(actual == release.sha256) { "安装包校验失败，请重试" }
            java.nio.file.Files.move(
                part.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
            progress(count)
            Log.i(TAG, "downloaded ${target.name} size=$count sha256=$actual")
            return target
        } finally {
            conn.disconnect()
            part.delete()
        }
    }

    /** 本地缓存文件名（按 versionCode，避免新旧混用）。 */
    internal fun apkFile(cacheDir: File, code: String): File =
        File(File(cacheDir, "updates"), "cse-$code-release.apk")
}

/** 一条正式版发布信息。 */
internal data class AppRelease(
    /** versionCode（纯数字字符串）。 */
    val versionCode: String,
    /** 展示用版本名（Release 标题）。 */
    val versionName: String,
    /** 更新说明（Release body）。 */
    val notes: String,
    /** 安装包下载地址。 */
    val url: String,
    /** 字节数。 */
    val size: Long,
    /** 小写十六进制 SHA-256。 */
    val sha256: String,
)
