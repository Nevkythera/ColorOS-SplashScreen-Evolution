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
 * - 正式版 tag 用**版本号**：`v2.2.15`（或 `2.2.15`），与 versionName 对应；
 * - asset 文件名**精确兼容两种命名**（均忽略大小写）：
 *   - 旧格式 `CSE-<版本号>-release.apk`（如 `CSE-2.2.15-release.apk`）；
 *   - 新格式 `CSE-<版本号>-Release-<MMddHHmm>-<abi>.apk`
 *     （如 `CSE-2.3.0-Release-12061503-arm64_v8a.apk`）；
 *   匹配时优先旧格式、再匹配新格式正则，不以宽松前缀兜底，避免误命中同前缀的其它 apk；
 * - 版本比较取 `X.Y.Z` 三段数值逐段比较，兼容 `v2.2` 这类两段写法（补 0）；
 * - asset 的 `browser_download_url` 必须属于本仓库 releases/download 路径；
 * - asset 需带 GitHub 自带 `digest`（`sha256:` 前缀），作为下载完整性校验基准。
 *
 * ## 安全链
 * 1. URL 归属校验（防跨仓库劫持）；
 * 2. digest 格式 + 大小区间校验；
 * 3. 下载流式 SHA-256 + size 双重校验，写 `.part` 临时文件，成功后原子替换；
 * 4. 安装前的包名 / 版本号 / 签名证书比对见 `UpdateDialog`。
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

    /** 版本号正则：可选 `v` 前缀 + 1~3 段数字，如 `v2.2.15` / `2.2` / `2` 。 */
    private val versionPattern = Regex("^v?(\\d+(?:\\.\\d+){0,2})")

    /**
     * 解析版本号为定长三段 `[major, minor, patch]`。
     * 无法解析（如 `main`、`v2.2.15-beta` 的非法前缀）返回 null。
     */
    internal fun parseVersion(value: String): LongArray? {
        val match = versionPattern.find(value.trim()) ?: return null
        val segments = match.groupValues[1].split(".").map { it.toLongOrNull() ?: return null }
        return LongArray(3) { i -> segments.getOrNull(i) ?: 0L }
    }

    /** 归一化版本号字符串：去首尾空白与 `v` 前缀，用于拼 asset 名与展示。 */
    internal fun normalizeVersion(value: String): String = value.trim().removePrefix("v")

    /** 远端版本号是否高于本地（三段数值逐位比较，全等视为非更新）。 */
    internal fun isNewer(remote: String, current: String): Boolean {
        val a = parseVersion(remote) ?: return false
        val b = parseVersion(current) ?: return false
        for (i in 0..2) {
            if (a[i] != b[i]) return a[i] > b[i]
        }
        return false
    }

    /**
     * 查询正式版。返回 null 表示「无可用更新」。
     *
     * @param currentVersion 本模块 versionName（如 `2.2.14`）
     * @throws Exception 网络错误 / HTTP 非 200 / 发布信息不合法（由调用方映射为文案）
     */
    internal fun latest(currentVersion: String): AppRelease? {
        val raw = fetch(API_LATEST, currentVersion)
        return parse(raw, currentVersion)
    }

    /**
     * 读取**当前版本**的 Release 更新说明（v547）。
     *
     * 检查更新页刚进入时还没有「新版本」Release 可展示，这里按 versionName
     * 请求 `releases/tags/v<当前版本>` 的 body，作为「更新内容」默认内容；
     * 检测到新版本后，UI 再切到新版本 Release 的 body。
     * 404 / 网络失败由调用方静默回退为空，不影响检测主流程。
     */
    internal fun currentReleaseNotes(currentVersion: String): String {
        val version = normalizeVersion(currentVersion)
        val raw = fetch(
            "https://api.github.com/repos/$UPDATE_REPOSITORY/releases/tags/v$version",
            currentVersion,
        )
        val root = JSONObject(raw)
        if (root.optBoolean("draft") || root.optBoolean("prerelease")) return ""
        // v548：原样返回 body；空说明交给 UI 统一显示「获取失败」文案，
        // 不再在这里塞占位串，避免与网络失败两条路径出现两套文案。
        return root.optString("body").trim()
    }

    private fun fetch(url: String, currentVersion: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "CSE/$currentVersion")
            when (val code = conn.responseCode) {
                200 -> return conn.inputStream.bufferedReader().use { it.readText() }
                404 -> throw IllegalStateException("更新源尚未发布正式版")
                else -> throw IllegalStateException("检测更新失败：HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    /** 新命名格式：`CSE-<版本>-Release-<MMddHHmm>-<abi>.apk`（小写 abi 可含下划线）。 */
    private fun datedAssetPattern(version: String): Regex =
        Regex(
            "CSE-${Regex.escape(version)}-Release-\\d{8}-[A-Za-z0-9_]+\\.apk",
            RegexOption.IGNORE_CASE,
        )

    /**
     * 判断 asset 名是否为当前版本的正式安装包（忽略大小写）：
     * - 旧格式精确相等 `CSE-<版本号>-release.apk`；
     * - 新格式正则 `CSE-<版本号>-Release-<MMddHHmm>-<abi>.apk`。
     *
     * 不用「前缀 + .apk 后缀」宽松兜底，避免把同前缀的调试包 / 其它 ABI 误判为正式包。
     */
    internal fun isReleaseAsset(name: String, version: String): Boolean {
        val legacy = "CSE-$version-release.apk"
        return name.equals(legacy, ignoreCase = true) ||
            datedAssetPattern(version).matches(name)
    }

    /**
     * 解析 GitHub Release JSON。tag 取版本号，与本地 versionName 比较；
     * asset 名精确兼容旧格式 `CSE-<版本号>-release.apk` 与新格式
     * `CSE-<版本号>-Release-<MMddHHmm>-<abi>.apk`。返回 null 表示「无新版本」。
     */
    internal fun parse(raw: String, currentVersion: String): AppRelease? {
        val root = JSONObject(raw)
        if (root.optBoolean("draft") || root.optBoolean("prerelease")) return null

        val tag = root.optString("tag_name").trim()
        if (!isNewer(tag, currentVersion)) return null

        val version = normalizeVersion(tag)
        val assets = root.optJSONArray("assets") ?: return null
        val asset = (0 until assets.length())
            .map { assets.optJSONObject(it) }
            .firstOrNull { candidate ->
                isReleaseAsset(candidate?.optString("name").orEmpty(), version)
            }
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

        val title = root.optString("name").ifBlank { version }
        val notes = root.optString("body").ifBlank { "此版本未提供更新说明" }
        return AppRelease(version, title, notes, url, size, digest)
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

    /** 本地缓存文件名（按版本号，避免新旧混用）。 */
    internal fun apkFile(cacheDir: File, version: String): File =
        File(File(cacheDir, "updates"), "cse-$version-release.apk")
}

/** 一条正式版发布信息。 */
internal data class AppRelease(
    /** 版本号（去 v 前缀），如 `2.2.15`。 */
    val version: String,
    /** 展示用 Release 标题。 */
    val title: String,
    /** 更新说明（Release body）。 */
    val notes: String,
    /** 安装包下载地址。 */
    val url: String,
    /** 字节数。 */
    val size: Long,
    /** 小写十六进制 SHA-256。 */
    val sha256: String,
)
