package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import android.content.Context
import android.net.Uri
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.data.XposedRepo
import org.json.JSONObject

/**
 * CSE 配置备份：JSON 文件导入 / 导出。
 *
 * 直接以 SharedPreferences 的 key → value 作为 [KEY_PREFERENCES] 内容，避免逐字段手写
 * 序列化时漏掉历史字段；导入时再按 [SUPPORTED_KEYS] 做类型校验，防止错误 JSON 把
 * SharedPreferences 写成 Hook 侧无法读取的类型而引发崩溃。
 */
object ConfigBackup {
    const val MIME_TYPE = "application/json"

    private const val FORMAT = "cse-config"
    private const val SCHEMA_VERSION = 1
    private const val KEY_FORMAT = "format"
    private const val KEY_SCHEMA_VERSION = "schemaVersion"
    private const val KEY_APP_VERSION = "appVersion"
    private const val KEY_VERSION_CODE = "versionCode"
    private const val KEY_EXPORTED_AT = "exportedAt"
    private const val KEY_PREFERENCES = "preferences"

    /** 与 Hook 侧 CoSSplashModule.KEY_PATTERN_M3E_ENABLED 逐字一致，App 侧无对应 UI 开关。 */
    private const val KEY_PATTERN_M3E_ENABLED = "pattern_m3e_enabled"

    private enum class ValueType {
        BOOLEAN,
        INT,
        LONG,
        STRING,
    }

    data class ExportResult(
        val count: Int,
        val schemaVersion: Int = SCHEMA_VERSION,
    )

    data class ImportResult(
        val imported: Int,
        val skipped: Int,
        val schemaVersion: Int,
        val appVersion: String?,
        /** Hook 进程是否已通过远程偏好收到本次导入。 */
        val systemStateSynced: Boolean,
    )

    class ConfigBackupException(message: String) : IllegalArgumentException(message)

    /** 允许写回的键与类型。未知键一律跳过，兼容未来版本但不冒险写入。 */
    private val SUPPORTED_KEYS = mapOf(
        CseConfig.KEY_UI_THEME to ValueType.INT,
        CseConfig.KEY_COUI_MONET to ValueType.BOOLEAN,
        CseConfig.KEY_AUTO_CHECK_UPDATE to ValueType.BOOLEAN,
        CseConfig.KEY_SETUP_WIZARD_DONE to ValueType.BOOLEAN,

        CseConfig.KEY_MASTER_SWITCH to ValueType.BOOLEAN,
        CseConfig.KEY_SCOPE_MODE to ValueType.STRING,
        CseConfig.KEY_SCOPE_PACKAGES to ValueType.STRING,
        CseConfig.KEY_SPLASH_ACQUIRE_SCOPE_MODE to ValueType.STRING,
        CseConfig.KEY_SPLASH_ACQUIRE_SCOPE_PACKAGES to ValueType.STRING,
        CseConfig.KEY_FORCE_SHOW_SPLASH_ENABLED to ValueType.BOOLEAN,
        CseConfig.KEY_FORCE_SHOW_SPLASH_PACKAGES to ValueType.STRING,
        CseConfig.KEY_FORCE_SHOW_SPLASH_REDUCE to ValueType.BOOLEAN,

        CseConfig.KEY_DISABLE_PREVIEW to ValueType.BOOLEAN,
        CseConfig.KEY_DRAW_ROUND_CORNER to ValueType.BOOLEAN,
        CseConfig.KEY_SHRINK_ICON to ValueType.INT,
        CseConfig.KEY_ICON_SCALE to ValueType.INT,
        CseConfig.KEY_REPLACE_ICON to ValueType.BOOLEAN,
        CseConfig.KEY_PARTICLE_TIME_MS to ValueType.INT,
        CseConfig.KEY_AOSP_TRANSITION to ValueType.BOOLEAN,

        CseConfig.KEY_UNLOCK_ANIM_ENABLED to ValueType.BOOLEAN,
        CseConfig.KEY_UNLOCK_ANIM_MODE_LEGACY to ValueType.INT,
        CseConfig.KEY_ICON_DYNAMIC_RADIUS_ENABLED to ValueType.BOOLEAN,
        CseConfig.KEY_UNLOCK_ENTER_ENABLED to ValueType.BOOLEAN,
        CseConfig.KEY_UNLOCK_START_SCALE to ValueType.INT,
        CseConfig.KEY_UNLOCK_RING_COUNT to ValueType.INT,
        CseConfig.KEY_UNLOCK_RING_DELAY to ValueType.INT,
        CseConfig.KEY_UNLOCK_ICON_DURATION to ValueType.INT,
        CseConfig.KEY_UNLOCK_FADE_DURATION to ValueType.INT,
        CseConfig.KEY_UNLOCK_START_DELAY to ValueType.INT,
        CseConfig.KEY_UNLOCK_TRANS_FACTOR to ValueType.INT,

        CseConfig.KEY_PREDICTIVE_BACK to ValueType.BOOLEAN,
        CseConfig.KEY_PB_BG_BLUR_ENABLED to ValueType.BOOLEAN,
        CseConfig.KEY_PB_BG_BLUR to ValueType.INT,
        CseConfig.KEY_PB_LAYER_BLUR to ValueType.BOOLEAN,
        CseConfig.KEY_DETAILED_LOG to ValueType.BOOLEAN,

        CseConfig.KEY_SPLASH_IMAGE_URI to ValueType.STRING,
        CseConfig.KEY_SPLASH_IMAGE_ENABLED to ValueType.BOOLEAN,
        CseConfig.KEY_SPLASH_IMAGE_ALPHA to ValueType.INT,
        CseConfig.KEY_SPLASH_MEDIA_KIND to ValueType.STRING,
        CseConfig.KEY_SPLASH_MEDIA_TRANSFORM to ValueType.STRING,
        CseConfig.KEY_SPLASH_MEDIA_VERSION to ValueType.LONG,

        CseConfig.KEY_ENABLE_MORPH_SHAPE to ValueType.BOOLEAN,
        CseConfig.KEY_LOADING_ANIM_MODE to ValueType.INT,
        CseConfig.KEY_MORPH_SHAPE_SCALE to ValueType.INT,
        CseConfig.KEY_LOADING_BAR_LENGTH to ValueType.INT,
        CseConfig.KEY_LOADING_BAR_THICKNESS to ValueType.INT,
        CseConfig.KEY_MORPH_SHAPE_COLOR_TYPE to ValueType.INT,
        CseConfig.KEY_ICON_OFFSET_X to ValueType.INT,
        CseConfig.KEY_ICON_OFFSET_Y to ValueType.INT,
        CseConfig.KEY_INDICATOR_OFFSET_X to ValueType.INT,
        CseConfig.KEY_INDICATOR_OFFSET_Y to ValueType.INT,

        CseConfig.KEY_REMOVE_ICON to ValueType.BOOLEAN,
        CseConfig.KEY_REMOVE_BRANDING_IMAGE to ValueType.BOOLEAN,
        CseConfig.KEY_SHOW_APP_NAME to ValueType.BOOLEAN,
        CseConfig.KEY_APP_NAME_TEXT_SIZE to ValueType.INT,
        CseConfig.KEY_APP_NAME_OFFSET_X to ValueType.INT,
        CseConfig.KEY_APP_NAME_OFFSET_Y to ValueType.INT,
        CseConfig.KEY_APP_NAME_COLOR_TYPE to ValueType.INT,
        CseConfig.KEY_APP_NAME_CUSTOM_COLOR to ValueType.STRING,
        CseConfig.KEY_APP_NAME_POSITION to ValueType.INT,
        CseConfig.KEY_APP_NAME_FONT_WEIGHT to ValueType.INT,
        CseConfig.KEY_APP_NAME_USE_ENGLISH to ValueType.BOOLEAN,
        CseConfig.KEY_APP_NAME_FONT_NAME to ValueType.STRING,
        CseConfig.KEY_APP_NAME_FONT_VERSION to ValueType.LONG,

        CseConfig.KEY_CHANGE_BG_COLOR_TYPE to ValueType.INT,
        CseConfig.KEY_BG_COLOR_MODE to ValueType.INT,
        CseConfig.KEY_ICON_BG_TINT to ValueType.INT,
        CseConfig.KEY_CUSTOM_BG_COLOR to ValueType.STRING,
        CseConfig.KEY_CUSTOM_BG_COLOR_NIGHT to ValueType.STRING,

        CseConfig.KEY_SHOW_LAUNCHER_ICON to ValueType.BOOLEAN,
        CseConfig.KEY_USE_BACKUP_ICON to ValueType.BOOLEAN,
        CseConfig.KEY_ENABLE_HOT_START_SPLASH to ValueType.BOOLEAN,
        CseConfig.KEY_MIN_SPLASH_SHOW_ENABLED to ValueType.BOOLEAN,
        CseConfig.KEY_MIN_SPLASH_SHOW_MS to ValueType.INT,
        CseConfig.KEY_EXIT_ANIM_MODE to ValueType.INT,
        CseConfig.KEY_EXIT_PARTICLE_DURATION to ValueType.INT,
        CseConfig.KEY_EXIT_PARTICLE_GPU to ValueType.BOOLEAN,

        CseConfig.KEY_PIN_M3E_ENABLED to ValueType.BOOLEAN,
        KEY_PATTERN_M3E_ENABLED to ValueType.BOOLEAN,
    )

    /** 把当前本地配置写成用户选择的 JSON 文件。 */
    fun exportToUri(context: Context, uri: Uri): ExportResult {
        val snapshot = XposedRepo.getInstance(context).snapshotPreferences()
        val preferences = JSONObject()
        snapshot.toSortedMap().forEach { (key, value) ->
            preferences.put(key, value)
        }

        val version = runCatching {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            packageInfo.versionName.orEmpty() to packageInfo.longVersionCode
        }.getOrDefault("" to 0L)

        val root = JSONObject().apply {
            put(KEY_FORMAT, FORMAT)
            put(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            put(KEY_APP_VERSION, version.first)
            put(KEY_VERSION_CODE, version.second)
            put(KEY_EXPORTED_AT, System.currentTimeMillis())
            put(KEY_PREFERENCES, preferences)
        }

        val output = context.contentResolver.openOutputStream(uri)
            ?: throw ConfigBackupException("无法写入目标文件")
        output.use { stream ->
            stream.write(root.toString(2).toByteArray(Charsets.UTF_8))
        }
        return ExportResult(count = preferences.length())
    }

    /**
     * 从 JSON 文件恢复配置。
     *
     * @param store 传入当前页面的 [ConfigStore] 时会在导入后同步刷新界面状态；
     *              启动引导页没有可复用的 store，留空即可。
     */
    fun importFromUri(
        context: Context,
        uri: Uri,
        store: ConfigStore? = null,
    ): ImportResult {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw ConfigBackupException("无法读取配置文件")
        val text = input.bufferedReader(Charsets.UTF_8).use { it.readText() }

        val root = runCatching { JSONObject(text) }
            .getOrElse { throw ConfigBackupException("文件不是合法 JSON") }

        if (root.optString(KEY_FORMAT) != FORMAT) {
            throw ConfigBackupException("不是 CSE 配置备份文件")
        }
        val schemaVersion = root.optInt(KEY_SCHEMA_VERSION, -1)
        if (schemaVersion !in 1..SCHEMA_VERSION) {
            throw ConfigBackupException("不支持的配置版本：$schemaVersion")
        }
        val preferences = root.optJSONObject(KEY_PREFERENCES)
            ?: throw ConfigBackupException("配置缺少 preferences 字段")

        val values = mutableMapOf<String, Any>()
        var skipped = 0
        val iterator = preferences.keys()
        while (iterator.hasNext()) {
            val key = iterator.next()
            val type = SUPPORTED_KEYS[key]
            if (type == null) {
                skipped++
                continue
            }
            val raw = preferences.opt(key)
            val value = when (type) {
                ValueType.BOOLEAN -> raw as? Boolean
                ValueType.INT -> raw as? Int
                ValueType.LONG -> when (raw) {
                    is Int -> raw.toLong()
                    is Long -> raw
                    else -> null
                }
                ValueType.STRING -> raw as? String
            }
            if (value == null) skipped++ else values[key] = value
        }
        if (values.isEmpty()) {
            throw ConfigBackupException("没有可导入的配置项")
        }

        val repo = XposedRepo.getInstance(context)
        repo.applyImportedPreferences(values)
        store?.refresh()

        return ImportResult(
            imported = values.size,
            skipped = skipped,
            schemaVersion = schemaVersion,
            appVersion = root.optString(KEY_APP_VERSION).takeIf { it.isNotBlank() },
            systemStateSynced = repo.isActive,
        )
    }
}
