package com.Nevkythera.ColorOSSplashScreenEvolution.data

import android.content.Context
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.ThemeColorPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * CSE 配置模型。
 *
 * 总开关化配置：
 *  - [masterSwitch]   -> 总开关（原 forceNative）。所有功能 Hook 前必须先验证它为 true。
 *  - [disablePreview] -> 「忽略应用SplashScreen动画」：清掉应用自带动画图标、回落原生大图标动画（已移到图标页）。
 *  - ripple 不独立成开关，跟随 [masterSwitch] 一并生效（E 层 Hook 由总开关控制）。
 *
 * 图标页：
 *  - [drawRoundCorner] -> 绘制 Splash Screen 图标圆角。
 *  - [iconScale]       -> 图标大小（百分比，100 = 原始大小）。
 *  - [replaceIcon]     -> 替换图标获取方式（改用 PackageManager 包服务取图；应用自带动画时保留）。
 *
 * 背景页：
 *  - [changeBgColorType] -> 0=不替换 / 1=跟随图标取色 / 2=莫奈取色 / 3=自定义颜色。
 *  - [bgColorMode]       -> 0=浅色 / 1=暗色 / 2=跟随系统。
 *  - [customBgColor]     -> 自定义背景颜色（浅色，ARGB 十六进制字符串）。
 *  - [customBgColorNight]-> 自定义背景颜色（暗色）。
 *
 * 界面开关：
 *  - [showLauncherIcon] -> 是否在桌面显示应用图标。
 */
data class CseConfig(
    val masterSwitch: Boolean = true,
    val disablePreview: Boolean = false,
    val drawRoundCorner: Boolean = false,
    /** 图标圆角程度（0~100，100 = 正圆）。仅在 [drawRoundCorner] 开启时有意义。 */
    val roundCornerRate: Int = ROUND_CORNER_RATE_DEFAULT,
    /** 圆角计算方式：0 = 普通圆角（圆弧），1 = G2 连续圆角（squircle）。 */
    val roundCornerMode: Int = ROUND_CORNER_MODE_DEFAULT,

    val iconScale: Int = ICON_SCALE_DEFAULT,
    val replaceIcon: Boolean = false,
    /** 还原 AOSP 应用过渡动画。 */
    val aospTransition: Boolean = false,

    /**
     * 仿 Pixel Launcher 进入桌面动画开关（单开关）。
     *
     * 曲线取自 AOSP `WorkspaceUnlockAnim`（0.9→1.0 scale + 15dp 上移，
     * EMPHASIZED_DECELERATE，633ms / 延迟 100ms），按 hotseat 中心缩放。
     * 仅 **com.android.launcher（桌面）进程**有意义；默认**开启**。
     */
    val unlockAnimEnabled: Boolean = UNLOCK_ANIM_ENABLED_DEFAULT,

    // ---- 桌面「打开/退出应用」过渡动画 → 类原生（曲线 + 时长）----
    // ---- 图标动态圆角（强制拉面条 + 圆角过渡）----
    /** 默认关闭。打开后强制三种图标动画走「拉面条」，并把圆角过渡开到最大。 */
    val iconDynamicRadiusEnabled: Boolean = ICON_DYNAMIC_RADIUS_ENABLED_DEFAULT,

    // ---- 作用域（splashscreen 白/黑名单）----
    /** "whitelist" / "blacklist"。 */
    val scopeMode: String = SCOPE_MODE_BLACKLIST,
    /** 换行分隔的包名列表。 */
    val scopePackages: String = "",

    // ---- 应用获取 SplashScreen 界面的独立作用域 ----
    /** "whitelist" / "blacklist"。默认黑名单：勾选的应用不受「禁止获取」影响。 */
    val splashAcquireScopeMode: String = SCOPE_MODE_BLACKLIST,
    /** 换行分隔的包名列表。 */
    val splashAcquireScopePackages: String = "",

    // ---- 强制显示遮罩（system_server 侧，按名单）----
    /** 总开关。默认关；关闭时 Hook 直接透传系统原生主题校验。 */
    val forceShowSplashEnabled: Boolean = false,
    /** 纯名单：换行分隔，勾选 = 强制显示遮罩。空名单 = 功能不生效。 */
    val forceShowSplashPackages: String = "",
    /**
     * 减少不必要的遮罩（默认开）。开启时仅对「从桌面 / 通知等系统界面发起」
     * 的启动放行，抑制应用内中转 Activity 误弹遮罩。
     */
    val forceShowSplashReduce: Boolean = true,

    // ---- 解锁动画全量可调参数（默认值 = 用户调定值；与 Hook 侧同步）----
    /** 子门控：进入桌面动画（默认开）。 */
    val unlockEnterEnabled: Boolean = false,
    /** 起始缩放（%，50~100，同时决定「离屏幕中心多近」）。 */
    val unlockStartScale: Int = UNLOCK_START_SCALE_DEFAULT,
    /** 错峰环数（1~8，1 = 无错峰）。 */
    val unlockRingCount: Int = UNLOCK_RING_COUNT_DEFAULT,
    /** 每环错峰步进（ms，0~200）。 */
    val unlockRingDelay: Int = UNLOCK_RING_DELAY_DEFAULT,
    /** 单图标位移+缩放时长（ms，100~2000）。 */
    val unlockIconDuration: Int = UNLOCK_ICON_DURATION_DEFAULT,
    /** 单图标淡入时长（ms，0~400）。 */
    val unlockFadeDuration: Int = UNLOCK_FADE_DURATION_DEFAULT,
    /** 起始延迟（ms，0~300）。 */
    val unlockStartDelay: Int = UNLOCK_START_DELAY_DEFAULT,
    /** 收缩位移系数（%，0~300；100 = 数学精确的绕中心刚体缩放）。 */
    val unlockTransFactor: Int = UNLOCK_TRANS_FACTOR_DEFAULT,

    /**
     * 仿 AOSP 返回手势指示器（胶囊 + 箭头，莫奈取色）。
     *
     * 仅 **ColorOS 17 / Android 17** 生效（C16.1 请到 COE App 使用）。
     */

    /**
     * 预测返回（predictive back）：放行 system_server 的否决链并还原 SystemUI 原生渲染。
     * 受总开关 [masterSwitch] 约束。默认开启。
     */
    val predictiveBack: Boolean = PREDICTIVE_BACK_DEFAULT,


    /**
     * 预返回背景模糊总开关：关闭 = 完全不建模糊层（含分层模糊）。默认关闭。
     */
    val pbBgBlurEnabled: Boolean = false,

    /**
     * 预测返回背景模糊半径上限（0~200，0 = 不显示模糊）。。
     *
     * 默认值由 0 → [DEFAULT_PB_BG_BLUR]。根因见 [DEFAULT_PB_BG_BLUR] 注释 ——
     * 把「预返回背景模糊」由滑块改成开关后，用户打开开关却因半径恒为 0
     * 而完全看不到模糊（Hook 侧 `pbBlurSetting() <= 0` 全线短路）。
     */
    val pbBgBlur: Int = DEFAULT_PB_BG_BLUR,

    /**
     * 分层模糊：type=2 时给**前台 activity** 单独加一层模糊。
     * 半径复用 [pbBgBlur]，行为学 type=3（拖拽随进度抬升、收尾归零）。默认关。
     */
    val pbLayerBlur: Boolean = false,

    /** 详细日志（写入 logcat，供排查；默认开启）。 */
    val detailedLog: Boolean = true,

    /**
     * 共享元素转场动画开关（纯本地 UI 偏好，默认开启，动画逻辑后续实现）。
     * 关闭时页面转场回退为标准水平滑动；开启时走 C17 界面下沉/模糊的共享元素语言。
     */
    val sharedElementTransition: Boolean = true,

    /** 自定义启动遮罩背景图片（内容 URI；空 = 未选）。 */
    val splashImageUri: String = "",
    /** 是否启用背景图片（开启后才有渲染）。 */
    val splashImageEnabled: Boolean = false,
    /** 图片不透明度（0~100，默认 100）。 */
    val splashImageAlpha: Int = 100,
    /** 背景媒体类型：image / gif / video。 */
    val splashMediaKind: String = "image",
    /** 背景媒体的归一化裁切变换（GIF/视频用；空 = 居中铺满）。 */
    val splashMediaTransform: String = "",
    /** 背景媒体版本号（换图/换视频时更新，供 SystemUI 侧判断缓存是否过期）。 */
    val splashMediaVersion: Long = 0L,

    /** 已单独设置背景的应用包名（换行分隔，勾选态与 Hook 命中判定共用）。默认为空，全部应用使用全局背景。 */
    val perAppBgPackages: String = "",
    /** 单应用背景元数据 JSON：包名 → {kind, transform, version}。 */
    val perAppBgMeta: String = "",

    /** 单个粒子自身的运动时长（毫秒，100~2000，默认 600）。 */
    val particleTimeMs: Int = PARTICLE_TIME_DEFAULT,
    /** 加载动画模式：0 = 不启用 / 1 = 几何图形 / 2 = 加载条。 */
    val loadingAnimMode: Int = LOADING_ANIM_NONE,
    /** 指示器大小：相对基准的倍率百分比（50~300，默认 100）。 */
    val morphShapeScale: Int = 100,
    /** 加载条长度（dp，[LOADING_BAR_LENGTH_MIN]~[LOADING_BAR_LENGTH_MAX]）。 */
    val loadingBarLength: Int = LOADING_BAR_LENGTH_DEFAULT,
    /** 加载条粗细（dp，[LOADING_BAR_THICKNESS_MIN]~[LOADING_BAR_THICKNESS_MAX]）。 */
    val loadingBarThickness: Int = LOADING_BAR_THICKNESS_DEFAULT,
    /** 指示器取色：0 = 莫奈取色，1 = 跟随应用图标取色。 */
    val morphShapeColorType: Int = 0,
    /** 图标水平位移（dp，默认 0 = 原位置）。 */
    val iconOffsetX: Int = 0,
    /** 图标垂直位移（dp）。 */
    val iconOffsetY: Int = 0,
    /** 加载动画指示器水平位移（dp，默认 0 = 原位置）。 */
    val indicatorOffsetX: Int = 0,
    /** 加载动画指示器垂直位移（dp）。 */
    val indicatorOffsetY: Int = 0,
    /** 移除图标：隐藏 SplashScreen 上的应用图标（与「移除底部图片」相互独立）。 */
    val removeIcon: Boolean = false,
    /** 移除底部图片：清掉应用自带的底部品牌图（与「移除图标」相互独立）。 */
    val removeBrandingImage: Boolean = false,
    /** 显示应用名称：在启动遮罩上显示被启动应用的名称。 */
    val showAppName: Boolean = false,
    /** 应用名称文本大小（sp）。 */
    val appNameTextSize: Int = APP_NAME_TEXT_SIZE_DEFAULT,
    /** 应用名称水平位移（dp，默认 0 = 中心正下方）。 */
    val appNameOffsetX: Int = 0,
    /** 应用名称垂直位移（dp）。 */
    val appNameOffsetY: Int = 0,
    /** 应用名称显示位置：0 = 图标正下方，1 = 底部。 */
    val appNamePosition: Int = APP_NAME_POS_BOTTOM,
    /** 应用名称取色：0 = 跟随图标，1 = 自定义颜色，2 = 跟随系统。 */
    val appNameColorType: Int = APP_NAME_COLOR_FROM_SYSTEM,
    /** 应用名称自定义颜色（ARGB 十六进制字符串）。 */
    val appNameCustomColor: String = "#FFFFFF",
    /** 应用名称字体粗细（100~900，默认 400）。 */
    val appNameFontWeight: Int = APP_NAME_FONT_WEIGHT_DEFAULT,
    /** 使用英语作为文本（应用支持英语时，否则用默认）。 */
    val appNameUseEnglish: Boolean = false,
    /** 自定义字体文件名（空 = 未选择）。 */
    val appNameFontName: String = "",
    /** 自定义字体版本（换字体时更新，供 SystemUI 判断缓存是否过期）。 */
    val appNameFontVersion: Long = 0L,
    val changeBgColorType: Int = 0,
    val bgColorMode: Int = 2,

    /**
     * 「跟随图标取色」的背景**染色浓度**（0~100，默认 [ICON_BG_TINT_DEFAULT]）。
     *
     * 只调彩度不够：L\*≈96 处 sRGB 色域很窄，蓝 / 橙等色相早顶到边界，
     * 实测 C\* 从 6 拉到 24 颜色完全不变。所以这个滑块同时驱动亮度与彩度。
     */
    val iconBgTint: Int = ICON_BG_TINT_DEFAULT,

    val customBgColor: String = "#FFFFFF",
    val customBgColorNight: String = "#000000",

    val showLauncherIcon: Boolean = true,

    /**
     * 是否使用备用桌面图标（MD3 四叶草 + 中心 CSE，莫奈取色）。
     *
     * 仅是 UI 态的持久化；真正的桌面切换由 [com.Nevkythera.ColorOSSplashScreenEvolution.util.LauncherIconController.setBackupIcon]
     * 通过两个互斥 activity-alias 的启用态完成。本字段用于：
     *   · 开关 UI 回显当前选择；
     *   · 「显示桌面图标」重新显示时恢复到用户选定的图标（preferBackup）；
     *   · 应用内顶栏 / 关于页图标跟随桌面当前图标。
     */
    val useBackupIcon: Boolean = false,
    /** 杂项：热启动也适用启动遮罩（Hook 系统框架 ActivityRecord）。 */
    val enableHotStartSplash: Boolean = false,

    /** 自定义最小遮罩显示时长：是否启用。 */
    val minSplashShowEnabled: Boolean = false,
    /** 自定义最小遮罩显示时长（ms）。 */
    val minSplashShowMs: Int = MIN_SPLASH_SHOW_MS_DEFAULT,

    /**
     * 退出动画效果：0 = 默认（Android 原生 ripple，不做任何修改）/ 1 = 粒子消失。
     * 见 [EXIT_MODE_DEFAULT] / [EXIT_MODE_PARTICLE]。
     */
    val exitAnimMode: Int = EXIT_MODE_DEFAULT,

    /** 粒子消失动画总时长（毫秒，[EXIT_DURATION_MIN]~[EXIT_DURATION_MAX]，默认 600）。 */
        val exitParticleDurationMs: Int = EXIT_DURATION_DEFAULT,

    /** 粒子退出动画是否使用 GPU 硬件位图（仅自定义动画生效），默认关。 */
    val exitParticleGpu: Boolean = false,

    /**
     * N. 锁屏 PIN 键盘替换为 M3E 风格按钮（默认开）。与 Hook 侧
     * [com.Nevkythera.ColorOSSplashScreenEvolution.xposed.CoSSplashModule.Companion.KEY_PIN_M3E_ENABLED]
     * 逐字一致；改动经 LSPosed 远程偏好实时同步到 SystemUI 进程。
     */
    val pinM3eEnabled: Boolean = PIN_M3E_ENABLED_DEFAULT,

    // ---- 应用 UI 主题（纯设置项，不影响 Hook）----
    /** 应用 UI 主题：0 = Material 3 Expressive（默认，完整保留）/ 1 = COUI 17。 */
    val uiTheme: Int = UI_THEME_M3E,
    /** COUI 主题色预设索引（见 ui.theme.ThemeColorPreset.ordinal），仅 COUI 主题下生效。 */
    val themeColorPreset: Int = 0,

    /**
     * 启动 App 时自动检查更新（纯本地 UI 偏好，默认开）。
     *
     * 控制 MainScreen 每次启动时的一次静默检查（跳过 6h 冷却，命中更新弹轻量提醒
     * [com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.UpdateReminderDialog]）。
     * 与检查更新页的手动检测互不干扰，同步远程 Hook 无意义故 syncRemote=false。
     */
    val autoCheckUpdate: Boolean = AUTO_CHECK_UPDATE_DEFAULT,

    /**
     * 启动引导是否已完成。默认 false（新安装 / 老用户升级都走一次引导），
     * 走完四页后写 true，之后启动不再显示。关于页「调试」组可重置回 false。
     * 纯本地偏好，不同步 Hook 进程（syncRemote=false）。
     */
    val setupWizardDone: Boolean = false,
    ) {
    companion object {
        const val PREFS_NAME = "cse_config"

        // ── 应用 UI 主题──
        const val KEY_UI_THEME = "ui_theme"
        const val KEY_THEME_COLOR_PRESET = "theme_color_preset"
        /** 旧版莫奈开关键，仅用于首次读取时迁移到 [KEY_THEME_COLOR_PRESET]。 */
        const val KEY_COUI_MONET = "coui_monet"
        /** 启动自动检查更新开关（默认开，纯本地偏好）。 */
        const val KEY_AUTO_CHECK_UPDATE = "auto_check_update"
        const val AUTO_CHECK_UPDATE_DEFAULT = true
        /** 启动引导完成标记（默认未完成，纯本地偏好）。 */
        const val KEY_SETUP_WIZARD_DONE = "setup_wizard_done"
        const val UI_THEME_M3E = 0
        const val UI_THEME_COUI = 1

        // ── 退出动画模式 ──
        /** 默认：不改动，保持 Android 自带的 ripple 退出动画。 */
        const val EXIT_MODE_DEFAULT = 0
        /** 粒子扩散：整屏粒子**同时**飞散（移动幅度更大）。 */
        const val EXIT_MODE_DIFFUSE = 1
        /** 粒子消散：整屏粒子从左到右**渐进**消失（Telegram 同款）。 */
        const val EXIT_MODE_DISSOLVE = 2

        /** 粒子动画时长范围与默认值（毫秒）。用户可调 200~2000。 */
        const val EXIT_DURATION_MIN = 200
        const val EXIT_DURATION_MAX = 2000
        const val EXIT_DURATION_DEFAULT = 600

        /** 单个粒子的运动时长：范围与默认值（毫秒）。 */
        const val PARTICLE_TIME_MIN = 100
        const val PARTICLE_TIME_MAX = 2000
        const val PARTICLE_TIME_DEFAULT = 600

        /** 自定义最小遮罩显示时长（ms）。 */
        const val MIN_SPLASH_SHOW_MS_DEFAULT = 400
        const val MIN_SPLASH_SHOW_MS_MIN = 100
        const val MIN_SPLASH_SHOW_MS_MAX = 60000

        /** 输入超过它时弹警告（拖慢进入应用速度）。 */
        const val MIN_SPLASH_SHOW_WARN_ABOVE = 1500

        fun normalizeParticleTime(raw: Int): Int =
            raw.coerceIn(PARTICLE_TIME_MIN, PARTICLE_TIME_MAX)

        /** 归一化退出动画模式（消化可能的非法值）。 */
        fun normalizeExitMode(raw: Int): Int = when (raw) {
            EXIT_MODE_DIFFUSE, EXIT_MODE_DISSOLVE -> raw
            else -> EXIT_MODE_DEFAULT
        }

        /** 归一化粒子时长到合法区间。 */
        fun normalizeExitDuration(raw: Int): Int =
            raw.coerceIn(EXIT_DURATION_MIN, EXIT_DURATION_MAX)

        // ── 图标取色背景：染色浓度 ──
        const val ICON_BG_TINT_MIN = 0
        const val ICON_BG_TINT_MAX = 100
        /** 默认 55：比"莫奈中性灰"档明显，又不至于喧宾夺主。 */
        const val ICON_BG_TINT_DEFAULT = 60

        // ── 图标大小 ──
        const val ICON_SCALE_MIN = 50
        const val ICON_SCALE_MAX = 150
        const val ICON_SCALE_DEFAULT = 100

        // 图标圆角：程度 0~100（100 = 正圆），方式 0=普通 / 1=G2 连续圆角。
        const val ROUND_CORNER_RATE_MIN = 0
        const val ROUND_CORNER_RATE_MAX = 100
        const val ROUND_CORNER_RATE_DEFAULT = 25
        const val ROUND_CORNER_MODE_NORMAL = 0
        const val ROUND_CORNER_MODE_G2 = 1
        const val ROUND_CORNER_MODE_DEFAULT = ROUND_CORNER_MODE_NORMAL

        // 总开关沿用旧 key，保证老用户升级后配置不丢
        const val KEY_MASTER_SWITCH = "force_native"

        // ---- 作用域（splashscreen 白/黑名单）----
        /** 作用域模式："blacklist"（默认，未被勾选的全部 hook）/"whitelist"（仅勾选的 hook）。 */
        const val KEY_SCOPE_MODE = "scope_mode"
        const val KEY_SCOPE_PACKAGES = "scope_packages"
        // ---- 应用获取 SplashScreen 界面的独立作用域 ----
        const val KEY_SPLASH_ACQUIRE_SCOPE_MODE = "splash_acquire_scope_mode"
        const val KEY_SPLASH_ACQUIRE_SCOPE_PACKAGES = "splash_acquire_scope_packages"
        // ---- 强制显示遮罩（与 Hook 侧 CoSSplashModule 逐字一致）----
        const val KEY_FORCE_SHOW_SPLASH_ENABLED = "force_show_splash_enabled"
        const val KEY_FORCE_SHOW_SPLASH_PACKAGES = "force_show_splash_packages"
        const val KEY_FORCE_SHOW_SPLASH_REDUCE = "force_show_splash_reduce"
        const val SCOPE_MODE_WHITELIST = "whitelist"
        const val SCOPE_MODE_BLACKLIST = "blacklist"
        const val KEY_DISABLE_PREVIEW = "disable_preview"
        const val KEY_DRAW_ROUND_CORNER = "draw_round_corner"
        const val KEY_ROUND_CORNER_RATE = "round_corner_rate"
        const val KEY_ROUND_CORNER_MODE = "round_corner_mode"
        const val KEY_SHRINK_ICON = "shrink_icon"
        const val KEY_ICON_SCALE = "icon_scale"
        const val KEY_REPLACE_ICON = "replace_icon"
        const val KEY_PARTICLE_TIME_MS = "exit_particle_time_ms"
        const val KEY_AOSP_TRANSITION = "aosp_transition"

        /**
         * 仿 Pixel 进入桌面动画开关键。
         *
         * ⚠ 与 Hook 侧 `CoSSplashModule` 私有 companion 里的同名常量**重复声明**
         * （沿袭 KEY_PREDICTIVE_BACK 的既有模式）：Hook 侧跑在 systemui/launcher
         * 进程、刻意与 App 侧解耦，改值时必须两边同步。
         */
        const val KEY_UNLOCK_ANIM_ENABLED = "unlock_anim_enabled"

        /**
         * 旧键（Int 三档）：0=OFF / 1=ColorOS / 2=Pixel。
         *
         * 仅做**一次性迁移**：读不到新键时读旧键，
         * OFF → false，其余（含 Pixel 档）→ true，迁移后写回新键。
         *
         * 公开（而非 private）是因为 [ConfigStore.read] 在 companion 外读它；
         * 仅迁移期可见，新代码不要引用。
         */
        const val KEY_UNLOCK_ANIM_MODE_LEGACY = "unlock_anim_mode"

        /** 默认关闭。 */
        const val UNLOCK_ANIM_ENABLED_DEFAULT = false

        // ---- 图标动态圆角 ----
        const val KEY_ICON_DYNAMIC_RADIUS_ENABLED = "icon_dynamic_radius_enabled"
        const val ICON_DYNAMIC_RADIUS_ENABLED_DEFAULT = false

        // ---- 解锁动画可调参数键与默认值（与 Hook 侧逐字同步）----
        const val KEY_UNLOCK_ENTER_ENABLED = "unlock_enter_enabled"
        const val KEY_UNLOCK_START_SCALE = "unlock_anim_start_scale"
        const val KEY_UNLOCK_RING_COUNT = "unlock_anim_ring_count"
        const val KEY_UNLOCK_RING_DELAY = "unlock_anim_ring_delay"
        const val KEY_UNLOCK_ICON_DURATION = "unlock_anim_icon_duration"
        const val KEY_UNLOCK_FADE_DURATION = "unlock_anim_fade_duration"
        const val KEY_UNLOCK_START_DELAY = "unlock_anim_start_delay"
        const val KEY_UNLOCK_TRANS_FACTOR = "unlock_anim_trans_factor"

        const val UNLOCK_START_SCALE_DEFAULT = 75
        const val UNLOCK_START_SCALE_MIN = 50
        const val UNLOCK_START_SCALE_MAX = 100
        const val UNLOCK_RING_COUNT_DEFAULT = 5
        const val UNLOCK_RING_COUNT_MIN = 1
        const val UNLOCK_RING_COUNT_MAX = 8
        const val UNLOCK_RING_DELAY_DEFAULT = 45
        const val UNLOCK_RING_DELAY_MIN = 0
        const val UNLOCK_RING_DELAY_MAX = 200
        const val UNLOCK_ICON_DURATION_DEFAULT = 800
        const val UNLOCK_ICON_DURATION_MIN = 100
        const val UNLOCK_ICON_DURATION_MAX = 2000
        const val UNLOCK_FADE_DURATION_DEFAULT = 175
        const val UNLOCK_FADE_DURATION_MIN = 0
        const val UNLOCK_FADE_DURATION_MAX = 400
        const val UNLOCK_START_DELAY_DEFAULT = 100
        const val UNLOCK_START_DELAY_MIN = 0
        const val UNLOCK_START_DELAY_MAX = 300
        const val UNLOCK_TRANS_FACTOR_DEFAULT = 150
        const val UNLOCK_TRANS_FACTOR_MIN = 0
        const val UNLOCK_TRANS_FACTOR_MAX = 300

        /** 预测返回总开关。 */
        const val KEY_PREDICTIVE_BACK = "predictive_back"

        /** 预返回背景模糊总开关：关闭 = 不建模糊层，组内子项置灰。 */
        const val KEY_PB_BG_BLUR_ENABLED = "pb_bg_blur_enabled"

        /** 预测返回背景模糊半径上限。 */
        const val KEY_PB_BG_BLUR = "pb_bg_blur"
        /** 分层模糊：type=2 前台 activity 独立一层。 */
        const val KEY_PB_LAYER_BLUR = "pb_layer_blur"

        /**
         * 预返回背景模糊的**默认半径**（dp）。
         *
         * 默认取 60dp 而非 0：Hook 侧 `pbBlurSetting()` 为 0 时 `pbBlurSetup` /
         * `pbLayerBlurCreate` 会**首行直接 return false**，用户打开开关也会完全没有模糊，
         * 且无任何可见反馈（日志 `blur_skip_* reason=setting_0`）。
         *
         * 取 60dp（0~200 区间的中低位）：开箱即有明显模糊，又不过分夸张。
         */
        const val DEFAULT_PB_BG_BLUR = 60

        /** 预测返回默认开启；总闸仍由 AOSP_TRANSITION 控制。 */
        const val PREDICTIVE_BACK_DEFAULT = true

        const val KEY_DETAILED_LOG = "detailed_log"
        /** 共享元素转场动画开关（纯本地 UI 偏好，默认开启）。 */
        const val KEY_SHARED_ELEMENT_TRANSITION = "shared_element_transition"
        const val SHARED_ELEMENT_TRANSITION_DEFAULT = true
        const val KEY_SPLASH_IMAGE_URI = "splash_image_uri"
        const val KEY_SPLASH_IMAGE_ENABLED = "splash_image_enabled"
        const val KEY_SPLASH_IMAGE_ALPHA = "splash_image_alpha"
        const val KEY_SPLASH_MEDIA_KIND = "splash_media_kind"
        const val KEY_SPLASH_MEDIA_TRANSFORM = "splash_media_transform"
        const val KEY_SPLASH_MEDIA_VERSION = "splash_media_version"
        /** 单应用自定义背景：包名名单（换行分隔）/ 元数据 JSON。 */
        const val KEY_PER_APP_BG_PACKAGES = "per_app_bg_packages"
        const val KEY_PER_APP_BG_META = "per_app_bg_meta"
        const val KEY_ENABLE_MORPH_SHAPE = "enable_morph_shape"
        const val KEY_LOADING_ANIM_MODE = "loading_anim_mode"
        const val KEY_MORPH_SHAPE_SCALE = "morph_shape_scale"
        const val KEY_LOADING_BAR_LENGTH = "loading_bar_length"
        const val KEY_LOADING_BAR_THICKNESS = "loading_bar_thickness"
        const val KEY_MORPH_SHAPE_COLOR_TYPE = "morph_shape_color_type"
        const val KEY_ICON_OFFSET_X = "icon_offset_x"
        const val KEY_ICON_OFFSET_Y = "icon_offset_y"
        const val KEY_INDICATOR_OFFSET_X = "indicator_offset_x"
        const val KEY_INDICATOR_OFFSET_Y = "indicator_offset_y"
        const val KEY_REMOVE_ICON = "remove_icon"
        const val KEY_REMOVE_BRANDING_IMAGE = "remove_branding_image"
        const val KEY_SHOW_APP_NAME = "show_app_name"
        const val KEY_APP_NAME_TEXT_SIZE = "app_name_text_size"
        const val KEY_APP_NAME_OFFSET_X = "app_name_offset_x"
        const val KEY_APP_NAME_OFFSET_Y = "app_name_offset_y"
        const val KEY_APP_NAME_COLOR_TYPE = "app_name_color_type"
        const val KEY_APP_NAME_CUSTOM_COLOR = "app_name_custom_color"
        const val KEY_APP_NAME_POSITION = "app_name_position"
        const val KEY_APP_NAME_FONT_WEIGHT = "app_name_font_weight"
        const val KEY_APP_NAME_USE_ENGLISH = "app_name_use_english"
        const val KEY_APP_NAME_FONT_NAME = "app_name_font_name"
        const val KEY_APP_NAME_FONT_VERSION = "app_name_font_version"
        const val KEY_CHANGE_BG_COLOR_TYPE = "change_bg_color_type"
        const val KEY_BG_COLOR_MODE = "bg_color_mode"
        /** 「跟随图标取色」背景染色浓度（0~100）。 */
        const val KEY_ICON_BG_TINT = "icon_bg_tint"
        const val KEY_CUSTOM_BG_COLOR = "custom_bg_color"
        const val KEY_CUSTOM_BG_COLOR_NIGHT = "custom_bg_color_night"

        const val KEY_SHOW_LAUNCHER_ICON = "show_launcher_icon"
        /** 备用桌面图标（四叶草 + CSE）。 */
        const val KEY_USE_BACKUP_ICON = "use_backup_icon"
        const val KEY_ENABLE_HOT_START_SPLASH = "enable_hot_start_splash"
        const val KEY_MIN_SPLASH_SHOW_ENABLED = "min_splash_show_enabled"
        const val KEY_MIN_SPLASH_SHOW_MS = "min_splash_show_ms"
        const val KEY_EXIT_ANIM_MODE = "exit_anim_mode"
        const val KEY_EXIT_PARTICLE_DURATION = "exit_particle_duration_ms"
        /** 粒子退出动画 GPU 硬件位图开关（仅自定义动画生效）。 */
        const val KEY_EXIT_PARTICLE_GPU = "exit_particle_gpu"

        /** N. 锁屏 PIN → M3E 键盘开关（默认关）。 */
        const val KEY_PIN_M3E_ENABLED = "pin_m3e_enabled"
        const val PIN_M3E_ENABLED_DEFAULT = false

        // ── 加载动画：模式 / 尺寸 / 位移 ──
        /** 不启用。 */
        const val LOADING_ANIM_NONE = 0
        /** MD3E 几何形变指示器。 */
        const val LOADING_ANIM_SHAPE = 1
        /** MD3 加载条。 */
        const val LOADING_ANIM_BAR = 2
        const val LOADING_BAR_LENGTH_MIN = 40
        const val LOADING_BAR_LENGTH_MAX = 480
        const val LOADING_BAR_LENGTH_DEFAULT = 160
        const val LOADING_BAR_THICKNESS_MIN = 2
        const val LOADING_BAR_THICKNESS_MAX = 24
        const val LOADING_BAR_THICKNESS_DEFAULT = 4
        /** 图标 / 指示器位移范围（dp）。 */
        const val OFFSET_MIN = -300
        const val OFFSET_MAX = 300

        // ── 应用名称 ──
        const val APP_NAME_TEXT_SIZE_MIN = 8
        const val APP_NAME_TEXT_SIZE_MAX = 48
        const val APP_NAME_TEXT_SIZE_DEFAULT = 14
        /** 取色：跟随应用图标。 */
        const val APP_NAME_COLOR_FROM_ICON = 0
        /** 取色：自定义颜色。 */
        const val APP_NAME_COLOR_CUSTOM = 1
        /** 取色：跟随系统。 */
        const val APP_NAME_COLOR_FROM_SYSTEM = 2

        // ── 应用名称显示位置 ──
        /** 图标正下方。 */
        const val APP_NAME_POS_BELOW_ICON = 0
        /** 底部（原品牌图所在位置）。 */
        const val APP_NAME_POS_BOTTOM = 1

        // ── 应用名称字体 ──
        const val APP_NAME_FONT_WEIGHT_MIN = 100
        const val APP_NAME_FONT_WEIGHT_MAX = 900
        const val APP_NAME_FONT_WEIGHT_DEFAULT = 400
    }
}

/**
 * 配置存储（App 侧门面）。
 *
 * 读写全部经由 [XposedRepo]：
 *  - 本地 SharedPreferences 保证模块未激活时界面依然可用；
 *  - 模块激活后同一份配置会同步写进 LSPosed 的远程偏好，
 *    Hook 进程即可实时读到。
 */
class ConfigStore(context: Context) {

    private val repo = XposedRepo.getInstance(context)
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(read())
    val state: StateFlow<CseConfig> = _state.asStateFlow()

    /** 配置被外部批量导入后调用，刷新 UI 持有的 StateFlow 并安排 Hook 配置刷新。 */
    fun refresh() {
        _state.value = read()
        HookConfigRefreshCoordinator.schedule(appContext)
    }

    /**
     * 清空全部配置、恢复默认。清完刷新 StateFlow 并安排 Hook 配置刷新；
     * 桌面图标启用态由调用方单独同步（涉及 activity-alias），主题由调用方决定是否 recreate。
     */
    fun clearAll() {
        repo.clearAllConfig()
        refresh()
    }

    fun read(): CseConfig = CseConfig(
        // 模块始终启用；force_native 键仅保留兼容，实际不读取。
        masterSwitch = true,
        disablePreview = repo.getBoolean(CseConfig.KEY_DISABLE_PREVIEW, false),
        drawRoundCorner = repo.getBoolean(CseConfig.KEY_DRAW_ROUND_CORNER, false),
        roundCornerRate = repo.getInt(
            CseConfig.KEY_ROUND_CORNER_RATE,
            CseConfig.ROUND_CORNER_RATE_DEFAULT
        ).coerceIn(CseConfig.ROUND_CORNER_RATE_MIN, CseConfig.ROUND_CORNER_RATE_MAX),
        roundCornerMode = repo.getInt(
            CseConfig.KEY_ROUND_CORNER_MODE,
            CseConfig.ROUND_CORNER_MODE_DEFAULT
        ).coerceIn(CseConfig.ROUND_CORNER_MODE_NORMAL, CseConfig.ROUND_CORNER_MODE_G2),
        iconScale = run {
            // 老配置只有「缩小图标」两态开关；开启时近似映射成 67%（/1.5）。
            val legacy = repo.getInt(CseConfig.KEY_SHRINK_ICON, 0)
            val def = if (legacy == 2) 67 else CseConfig.ICON_SCALE_DEFAULT
            repo.getInt(CseConfig.KEY_ICON_SCALE, def)
                .coerceIn(CseConfig.ICON_SCALE_MIN, CseConfig.ICON_SCALE_MAX)
        },
        replaceIcon = repo.getBoolean(CseConfig.KEY_REPLACE_ICON, false),
        aospTransition = repo.getBoolean(CseConfig.KEY_AOSP_TRANSITION, false),
        unlockAnimEnabled = run {
            // 三档 Int → 布尔。新键存在 → 直接读；否则按 旧键迁移
            // （OFF→false，ColorOS/Pixel 档→true）。Hook 侧 CoSSplashModule 同步
            // 同一套解析（远程偏好里同样可能只剩旧键），两边永远一致。
            if (repo.contains(CseConfig.KEY_UNLOCK_ANIM_ENABLED)) {
                repo.getBoolean(CseConfig.KEY_UNLOCK_ANIM_ENABLED, CseConfig.UNLOCK_ANIM_ENABLED_DEFAULT)
            } else {
                repo.getInt(CseConfig.KEY_UNLOCK_ANIM_MODE_LEGACY, 1) != 0
            }
        },
        iconDynamicRadiusEnabled = repo.getBoolean(
            CseConfig.KEY_ICON_DYNAMIC_RADIUS_ENABLED, CseConfig.ICON_DYNAMIC_RADIUS_ENABLED_DEFAULT
        ),
        scopeMode = repo.getString(CseConfig.KEY_SCOPE_MODE, CseConfig.SCOPE_MODE_BLACKLIST),
        scopePackages = repo.getString(CseConfig.KEY_SCOPE_PACKAGES, ""),
        splashAcquireScopeMode = repo.getString(
            CseConfig.KEY_SPLASH_ACQUIRE_SCOPE_MODE, CseConfig.SCOPE_MODE_BLACKLIST
        ),
        splashAcquireScopePackages = repo.getString(CseConfig.KEY_SPLASH_ACQUIRE_SCOPE_PACKAGES, ""),
        forceShowSplashEnabled = repo.getBoolean(CseConfig.KEY_FORCE_SHOW_SPLASH_ENABLED, false),
        forceShowSplashPackages = repo.getString(CseConfig.KEY_FORCE_SHOW_SPLASH_PACKAGES, ""),
        forceShowSplashReduce = repo.getBoolean(CseConfig.KEY_FORCE_SHOW_SPLASH_REDUCE, true),
        unlockEnterEnabled = repo.getBoolean(CseConfig.KEY_UNLOCK_ENTER_ENABLED, false),
        unlockStartScale = repo.getInt(
            CseConfig.KEY_UNLOCK_START_SCALE, CseConfig.UNLOCK_START_SCALE_DEFAULT
        ).coerceIn(CseConfig.UNLOCK_START_SCALE_MIN, CseConfig.UNLOCK_START_SCALE_MAX),
        unlockRingCount = repo.getInt(
            CseConfig.KEY_UNLOCK_RING_COUNT, CseConfig.UNLOCK_RING_COUNT_DEFAULT
        ).coerceIn(CseConfig.UNLOCK_RING_COUNT_MIN, CseConfig.UNLOCK_RING_COUNT_MAX),
        unlockRingDelay = repo.getInt(
            CseConfig.KEY_UNLOCK_RING_DELAY, CseConfig.UNLOCK_RING_DELAY_DEFAULT
        ).coerceIn(CseConfig.UNLOCK_RING_DELAY_MIN, CseConfig.UNLOCK_RING_DELAY_MAX),
        unlockIconDuration = repo.getInt(
            CseConfig.KEY_UNLOCK_ICON_DURATION, CseConfig.UNLOCK_ICON_DURATION_DEFAULT
        ).coerceIn(CseConfig.UNLOCK_ICON_DURATION_MIN, CseConfig.UNLOCK_ICON_DURATION_MAX),
        unlockFadeDuration = repo.getInt(
            CseConfig.KEY_UNLOCK_FADE_DURATION, CseConfig.UNLOCK_FADE_DURATION_DEFAULT
        ).coerceIn(CseConfig.UNLOCK_FADE_DURATION_MIN, CseConfig.UNLOCK_FADE_DURATION_MAX),
        unlockStartDelay = repo.getInt(
            CseConfig.KEY_UNLOCK_START_DELAY, CseConfig.UNLOCK_START_DELAY_DEFAULT
        ).coerceIn(CseConfig.UNLOCK_START_DELAY_MIN, CseConfig.UNLOCK_START_DELAY_MAX),
        unlockTransFactor = repo.getInt(
            CseConfig.KEY_UNLOCK_TRANS_FACTOR, CseConfig.UNLOCK_TRANS_FACTOR_DEFAULT
        ).coerceIn(CseConfig.UNLOCK_TRANS_FACTOR_MIN, CseConfig.UNLOCK_TRANS_FACTOR_MAX),
        predictiveBack = repo.getBoolean(
            CseConfig.KEY_PREDICTIVE_BACK, CseConfig.PREDICTIVE_BACK_DEFAULT
        ),
        pbBgBlurEnabled = repo.getBoolean(CseConfig.KEY_PB_BG_BLUR_ENABLED, false),
        pbBgBlur = repo.getInt(
            CseConfig.KEY_PB_BG_BLUR, CseConfig.DEFAULT_PB_BG_BLUR
        ).coerceIn(0, 200),
        pbLayerBlur = repo.getBoolean(CseConfig.KEY_PB_LAYER_BLUR, false),
        detailedLog = repo.getBoolean(CseConfig.KEY_DETAILED_LOG, true),
        sharedElementTransition = repo.getBoolean(
            CseConfig.KEY_SHARED_ELEMENT_TRANSITION,
            CseConfig.SHARED_ELEMENT_TRANSITION_DEFAULT,
        ),
        splashImageUri = repo.getString(CseConfig.KEY_SPLASH_IMAGE_URI, "") ?: "",
        splashImageEnabled = repo.getBoolean(CseConfig.KEY_SPLASH_IMAGE_ENABLED, false),
        splashImageAlpha = repo.getInt(CseConfig.KEY_SPLASH_IMAGE_ALPHA, 100).coerceIn(0, 100),
        splashMediaKind = repo.getString(CseConfig.KEY_SPLASH_MEDIA_KIND, "image") ?: "image",
        splashMediaTransform = repo.getString(CseConfig.KEY_SPLASH_MEDIA_TRANSFORM, "") ?: "",
        splashMediaVersion = repo.getLong(CseConfig.KEY_SPLASH_MEDIA_VERSION, 0L),
        perAppBgPackages = repo.getString(CseConfig.KEY_PER_APP_BG_PACKAGES, "") ?: "",
        perAppBgMeta = repo.getString(CseConfig.KEY_PER_APP_BG_META, "") ?: "",
        particleTimeMs = CseConfig.normalizeParticleTime(
            repo.getInt(CseConfig.KEY_PARTICLE_TIME_MS, CseConfig.PARTICLE_TIME_DEFAULT)
        ),
        loadingAnimMode = run {
            val raw = repo.getInt(CseConfig.KEY_LOADING_ANIM_MODE, -1)
            if (raw in CseConfig.LOADING_ANIM_NONE..CseConfig.LOADING_ANIM_BAR) raw
            else if (repo.getBoolean(CseConfig.KEY_ENABLE_MORPH_SHAPE, false)) CseConfig.LOADING_ANIM_SHAPE
            else CseConfig.LOADING_ANIM_NONE
        },
        morphShapeScale = repo.getInt(CseConfig.KEY_MORPH_SHAPE_SCALE, 100),
        loadingBarLength = repo.getInt(
            CseConfig.KEY_LOADING_BAR_LENGTH, CseConfig.LOADING_BAR_LENGTH_DEFAULT
        ).coerceIn(CseConfig.LOADING_BAR_LENGTH_MIN, CseConfig.LOADING_BAR_LENGTH_MAX),
        loadingBarThickness = repo.getInt(
            CseConfig.KEY_LOADING_BAR_THICKNESS, CseConfig.LOADING_BAR_THICKNESS_DEFAULT
        ).coerceIn(CseConfig.LOADING_BAR_THICKNESS_MIN, CseConfig.LOADING_BAR_THICKNESS_MAX),
        morphShapeColorType = repo.getInt(CseConfig.KEY_MORPH_SHAPE_COLOR_TYPE, 0),
        iconOffsetX = repo.getInt(CseConfig.KEY_ICON_OFFSET_X, 0)
            .coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX),
        iconOffsetY = repo.getInt(CseConfig.KEY_ICON_OFFSET_Y, 0)
            .coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX),
        indicatorOffsetX = repo.getInt(CseConfig.KEY_INDICATOR_OFFSET_X, 0)
            .coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX),
        indicatorOffsetY = repo.getInt(CseConfig.KEY_INDICATOR_OFFSET_Y, 0)
            .coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX),
        removeIcon = repo.getBoolean(CseConfig.KEY_REMOVE_ICON, false),
        removeBrandingImage = repo.getBoolean(CseConfig.KEY_REMOVE_BRANDING_IMAGE, false),
        showAppName = repo.getBoolean(CseConfig.KEY_SHOW_APP_NAME, false),
        appNameTextSize = repo.getInt(
            CseConfig.KEY_APP_NAME_TEXT_SIZE, CseConfig.APP_NAME_TEXT_SIZE_DEFAULT
        ).coerceIn(CseConfig.APP_NAME_TEXT_SIZE_MIN, CseConfig.APP_NAME_TEXT_SIZE_MAX),
        appNameOffsetX = repo.getInt(CseConfig.KEY_APP_NAME_OFFSET_X, 0)
            .coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX),
        appNameOffsetY = repo.getInt(CseConfig.KEY_APP_NAME_OFFSET_Y, 0)
            .coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX),
        appNamePosition = repo.getInt(
            CseConfig.KEY_APP_NAME_POSITION, CseConfig.APP_NAME_POS_BOTTOM
        ),
        appNameColorType = repo.getInt(
            CseConfig.KEY_APP_NAME_COLOR_TYPE, CseConfig.APP_NAME_COLOR_FROM_SYSTEM
        ),
        appNameCustomColor = repo.getString(CseConfig.KEY_APP_NAME_CUSTOM_COLOR, "#FFFFFF"),
        appNameFontWeight = repo.getInt(
            CseConfig.KEY_APP_NAME_FONT_WEIGHT, CseConfig.APP_NAME_FONT_WEIGHT_DEFAULT
        ).coerceIn(CseConfig.APP_NAME_FONT_WEIGHT_MIN, CseConfig.APP_NAME_FONT_WEIGHT_MAX),
        appNameUseEnglish = repo.getBoolean(CseConfig.KEY_APP_NAME_USE_ENGLISH, false),
        appNameFontName = repo.getString(CseConfig.KEY_APP_NAME_FONT_NAME, ""),
        appNameFontVersion = repo.getLong(CseConfig.KEY_APP_NAME_FONT_VERSION, 0L),
        changeBgColorType = repo.getInt(CseConfig.KEY_CHANGE_BG_COLOR_TYPE, 0),
        bgColorMode = repo.getInt(CseConfig.KEY_BG_COLOR_MODE, 2),
        iconBgTint = repo.getInt(CseConfig.KEY_ICON_BG_TINT, CseConfig.ICON_BG_TINT_DEFAULT)
            .coerceIn(CseConfig.ICON_BG_TINT_MIN, CseConfig.ICON_BG_TINT_MAX),
        customBgColor = repo.getString(CseConfig.KEY_CUSTOM_BG_COLOR, "#FFFFFF"),
        customBgColorNight = repo.getString(CseConfig.KEY_CUSTOM_BG_COLOR_NIGHT, "#000000"),
        showLauncherIcon = repo.getBoolean(CseConfig.KEY_SHOW_LAUNCHER_ICON, true),
        useBackupIcon = repo.getBoolean(CseConfig.KEY_USE_BACKUP_ICON, false),
        enableHotStartSplash = repo.getBoolean(CseConfig.KEY_ENABLE_HOT_START_SPLASH, false),
        minSplashShowEnabled = repo.getBoolean(CseConfig.KEY_MIN_SPLASH_SHOW_ENABLED, false),
        minSplashShowMs = repo.getInt(
            CseConfig.KEY_MIN_SPLASH_SHOW_MS, CseConfig.MIN_SPLASH_SHOW_MS_DEFAULT
        ).coerceIn(CseConfig.MIN_SPLASH_SHOW_MS_MIN, CseConfig.MIN_SPLASH_SHOW_MS_MAX),
        exitAnimMode = CseConfig.normalizeExitMode(
            repo.getInt(CseConfig.KEY_EXIT_ANIM_MODE, CseConfig.EXIT_MODE_DEFAULT)
        ),
        exitParticleDurationMs = CseConfig.normalizeExitDuration(
            repo.getInt(CseConfig.KEY_EXIT_PARTICLE_DURATION, CseConfig.EXIT_DURATION_DEFAULT)
        ),
        exitParticleGpu = repo.getBoolean(CseConfig.KEY_EXIT_PARTICLE_GPU, false),
        pinM3eEnabled = repo.getBoolean(CseConfig.KEY_PIN_M3E_ENABLED, CseConfig.PIN_M3E_ENABLED_DEFAULT),
        uiTheme = repo.getInt(CseConfig.KEY_UI_THEME, CseConfig.UI_THEME_M3E)
            .coerceIn(CseConfig.UI_THEME_M3E, CseConfig.UI_THEME_COUI),
        themeColorPreset = if (repo.contains(CseConfig.KEY_THEME_COLOR_PRESET)) {
            repo.getInt(CseConfig.KEY_THEME_COLOR_PRESET, 0)
        } else {
            ThemeColorPreset.fromLegacyMonet(repo.getBoolean(CseConfig.KEY_COUI_MONET, false))
        },
        autoCheckUpdate = repo.getBoolean(
            CseConfig.KEY_AUTO_CHECK_UPDATE, CseConfig.AUTO_CHECK_UPDATE_DEFAULT
        ),
        setupWizardDone = repo.getBoolean(CseConfig.KEY_SETUP_WIZARD_DONE, false)
    )

    fun setScopeMode(value: String) =
        update(CseConfig.KEY_SCOPE_MODE, if (value == CseConfig.SCOPE_MODE_WHITELIST) value else CseConfig.SCOPE_MODE_BLACKLIST)

    /** 换行分隔的包名列表，去重去空后写回。 */
    fun setScopePackages(value: String) =
        update(
            CseConfig.KEY_SCOPE_PACKAGES,
            value.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
        )

    // ---- 应用获取 SplashScreen 界面的独立作用域 ----
    fun setSplashAcquireScopeMode(value: String) =
        update(
            CseConfig.KEY_SPLASH_ACQUIRE_SCOPE_MODE,
            if (value == CseConfig.SCOPE_MODE_WHITELIST) value else CseConfig.SCOPE_MODE_BLACKLIST
        )

    /** 换行分隔的包名列表，去重去空后写回。 */
    fun setSplashAcquireScopePackages(value: String) =
        update(
            CseConfig.KEY_SPLASH_ACQUIRE_SCOPE_PACKAGES,
            value.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
        )

    // ---- 强制显示遮罩（写入即同步到 system_server 的远程偏好）----
    fun setForceShowSplashEnabled(value: Boolean) =
        update(CseConfig.KEY_FORCE_SHOW_SPLASH_ENABLED, value)

    fun setForceShowSplashReduce(value: Boolean) =
        update(CseConfig.KEY_FORCE_SHOW_SPLASH_REDUCE, value)

    /** 换行分隔的强制显示名单，去重去空后写回。 */
    fun setForceShowSplashPackages(value: String) =
        update(
            CseConfig.KEY_FORCE_SHOW_SPLASH_PACKAGES,
            value.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
        )

    fun setMasterSwitch(value: Boolean) = update(CseConfig.KEY_MASTER_SWITCH, value)
    fun setDisablePreview(value: Boolean) = update(CseConfig.KEY_DISABLE_PREVIEW, value)
    fun setDrawRoundCorner(value: Boolean) = update(CseConfig.KEY_DRAW_ROUND_CORNER, value)
    fun setRoundCornerRate(value: Int) = update(
        CseConfig.KEY_ROUND_CORNER_RATE,
        value.coerceIn(CseConfig.ROUND_CORNER_RATE_MIN, CseConfig.ROUND_CORNER_RATE_MAX)
    )
    fun setRoundCornerMode(value: Int) = update(
        CseConfig.KEY_ROUND_CORNER_MODE,
        value.coerceIn(CseConfig.ROUND_CORNER_MODE_NORMAL, CseConfig.ROUND_CORNER_MODE_G2)
    )
    fun setIconScale(value: Int) = update(
        CseConfig.KEY_ICON_SCALE,
        value.coerceIn(CseConfig.ICON_SCALE_MIN, CseConfig.ICON_SCALE_MAX)
    )
    fun setReplaceIcon(value: Boolean) = update(CseConfig.KEY_REPLACE_ICON, value)
    fun setDetailedLog(value: Boolean) = update(CseConfig.KEY_DETAILED_LOG, value)

    /** 写共享元素转场动画开关（纯本地 UI 偏好）。 */
    fun setSharedElementTransition(value: Boolean) =
        update(CseConfig.KEY_SHARED_ELEMENT_TRANSITION, value)

    fun setSplashImageUri(value: String) = update(CseConfig.KEY_SPLASH_IMAGE_URI, value)

    fun setSplashImageEnabled(value: Boolean) =
        update(CseConfig.KEY_SPLASH_IMAGE_ENABLED, value)

    fun setSplashImageAlpha(value: Int) =
        update(CseConfig.KEY_SPLASH_IMAGE_ALPHA, value.coerceIn(0, 100))

    fun setSplashMediaKind(value: String) = update(CseConfig.KEY_SPLASH_MEDIA_KIND, value)

    fun setSplashMediaTransform(value: String) =
        update(CseConfig.KEY_SPLASH_MEDIA_TRANSFORM, value)

    fun setSplashMediaVersion(value: Long) = update(CseConfig.KEY_SPLASH_MEDIA_VERSION, value)

    /**
     * 记录某个应用的单应用背景元数据，并保证包名进入名单。
     * 元数据用 JSON 对象按包名索引，Hook 侧按当前启动包名取出 kind/transform/version/alpha。
     */
    fun setPerAppBgMedia(
        currentMetaJson: String,
        currentPackages: String,
        pkg: String,
        kind: String,
        transform: String,
        version: Long,
        alpha: Int = 100
    ) {
        val root = runCatching { org.json.JSONObject(currentMetaJson) }
            .getOrDefault(org.json.JSONObject())
        val entry = org.json.JSONObject().apply {
            put("k", kind)
            put("t", transform)
            put("v", version)
            put("a", alpha.coerceIn(0, 100))
        }
        root.put(pkg, entry)
        val packages = currentPackages.split('\n').map { it.trim() }
            .filter { it.isNotEmpty() }.toMutableSet()
        packages.add(pkg)
        update(CseConfig.KEY_PER_APP_BG_META, root.toString())
        update(CseConfig.KEY_PER_APP_BG_PACKAGES, packages.joinToString("\n"))
    }

    /** 只更新某个应用的单应用背景不透明度，其余元数据保持不变。 */
    fun setPerAppBgAlpha(currentMetaJson: String, pkg: String, alpha: Int) {
        val root = runCatching { org.json.JSONObject(currentMetaJson) }
            .getOrDefault(org.json.JSONObject())
        val entry = root.optJSONObject(pkg) ?: org.json.JSONObject()
        entry.put("a", alpha.coerceIn(0, 100))
        root.put(pkg, entry)
        update(CseConfig.KEY_PER_APP_BG_META, root.toString())
    }

    /** 移除某个应用的单应用背景（删元数据 + 移出名单）。媒体文件由调用方单独删除。 */
    fun removePerAppBg(currentMetaJson: String, currentPackages: String, pkg: String) {
        val root = runCatching { org.json.JSONObject(currentMetaJson) }
            .getOrDefault(org.json.JSONObject())
        root.remove(pkg)
        val packages = currentPackages.split('\n').map { it.trim() }
            .filter { it.isNotEmpty() && it != pkg }.toMutableSet()
        update(CseConfig.KEY_PER_APP_BG_META, root.toString())
        update(CseConfig.KEY_PER_APP_BG_PACKAGES, packages.joinToString("\n"))
    }

    /** 清空全部单应用背景配置（元数据 + 名单）。媒体文件由调用方单独删除。 */
    fun clearAllPerAppBg() {
        update(CseConfig.KEY_PER_APP_BG_META, "")
        update(CseConfig.KEY_PER_APP_BG_PACKAGES, "")
    }

    fun setAospTransition(value: Boolean) = update(CseConfig.KEY_AOSP_TRANSITION, value)

    /** 写仿 Pixel 进入桌面动画开关。 */
    fun setUnlockAnimEnabled(value: Boolean) =
        update(CseConfig.KEY_UNLOCK_ANIM_ENABLED, value)

    /** 写图标动态圆角开关（hook 侧每次动画实时重读）。 */
    fun setIconDynamicRadiusEnabled(value: Boolean) =
        update(CseConfig.KEY_ICON_DYNAMIC_RADIUS_ENABLED, value)

    /** 写解锁动画可调参数（滑条实时生效，hook 侧每次解锁实时重读）。 */
    fun setUnlockEnterEnabled(value: Boolean) =
        update(CseConfig.KEY_UNLOCK_ENTER_ENABLED, value)
    fun setUnlockStartScale(value: Int) = update(CseConfig.KEY_UNLOCK_START_SCALE, value)
    fun setUnlockRingCount(value: Int) = update(CseConfig.KEY_UNLOCK_RING_COUNT, value)
    fun setUnlockRingDelay(value: Int) = update(CseConfig.KEY_UNLOCK_RING_DELAY, value)
    fun setUnlockIconDuration(value: Int) = update(CseConfig.KEY_UNLOCK_ICON_DURATION, value)
    fun setUnlockFadeDuration(value: Int) = update(CseConfig.KEY_UNLOCK_FADE_DURATION, value)
    fun setUnlockStartDelay(value: Int) = update(CseConfig.KEY_UNLOCK_START_DELAY, value)
    fun setUnlockTransFactor(value: Int) = update(CseConfig.KEY_UNLOCK_TRANS_FACTOR, value)
    fun setPredictiveBack(value: Boolean) = update(CseConfig.KEY_PREDICTIVE_BACK, value)

    /** 预返回背景模糊总开关。 */
    fun setPbBgBlurEnabled(value: Boolean) = update(CseConfig.KEY_PB_BG_BLUR_ENABLED, value)

    /** 设置预测返回背景模糊半径上限（0 = 关闭）。 */
    fun setPbBgBlur(value: Int) = update(CseConfig.KEY_PB_BG_BLUR, value.coerceIn(0, 200))

    /** 设置分层模糊开关（type=2 前台 activity 独立一层）。 */
    fun setPbLayerBlur(value: Boolean) = update(CseConfig.KEY_PB_LAYER_BLUR, value)


    fun setParticleTimeMs(value: Int) =
        update(CseConfig.KEY_PARTICLE_TIME_MS, CseConfig.normalizeParticleTime(value))
    fun setLoadingAnimMode(value: Int) = update(CseConfig.KEY_LOADING_ANIM_MODE, value)
    fun setMorphShapeScale(value: Int) = update(CseConfig.KEY_MORPH_SHAPE_SCALE, value)
    fun setLoadingBarLength(value: Int) = update(
        CseConfig.KEY_LOADING_BAR_LENGTH,
        value.coerceIn(CseConfig.LOADING_BAR_LENGTH_MIN, CseConfig.LOADING_BAR_LENGTH_MAX)
    )

    fun setLoadingBarThickness(value: Int) = update(
        CseConfig.KEY_LOADING_BAR_THICKNESS,
        value.coerceIn(CseConfig.LOADING_BAR_THICKNESS_MIN, CseConfig.LOADING_BAR_THICKNESS_MAX)
    )

    fun setMorphShapeColorType(value: Int) =
        update(CseConfig.KEY_MORPH_SHAPE_COLOR_TYPE, value)

    fun setIconOffsetX(value: Int) = update(
        CseConfig.KEY_ICON_OFFSET_X, value.coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX)
    )

    fun setIconOffsetY(value: Int) = update(
        CseConfig.KEY_ICON_OFFSET_Y, value.coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX)
    )

    fun setIndicatorOffsetX(value: Int) = update(
        CseConfig.KEY_INDICATOR_OFFSET_X, value.coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX)
    )

    fun setIndicatorOffsetY(value: Int) = update(
        CseConfig.KEY_INDICATOR_OFFSET_Y, value.coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX)
    )
    fun setRemoveIcon(value: Boolean) = update(CseConfig.KEY_REMOVE_ICON, value)

    fun setRemoveBrandingImage(value: Boolean) =
        update(CseConfig.KEY_REMOVE_BRANDING_IMAGE, value)

    fun setShowAppName(value: Boolean) = update(CseConfig.KEY_SHOW_APP_NAME, value)

    fun setAppNameTextSize(value: Int) = update(
        CseConfig.KEY_APP_NAME_TEXT_SIZE,
        value.coerceIn(CseConfig.APP_NAME_TEXT_SIZE_MIN, CseConfig.APP_NAME_TEXT_SIZE_MAX)
    )

    fun setAppNameOffsetX(value: Int) = update(
        CseConfig.KEY_APP_NAME_OFFSET_X, value.coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX)
    )

    fun setAppNameOffsetY(value: Int) = update(
        CseConfig.KEY_APP_NAME_OFFSET_Y, value.coerceIn(CseConfig.OFFSET_MIN, CseConfig.OFFSET_MAX)
    )

    fun setAppNamePosition(value: Int) = update(CseConfig.KEY_APP_NAME_POSITION, value)

    fun setAppNameColorType(value: Int) = update(CseConfig.KEY_APP_NAME_COLOR_TYPE, value)

    fun setAppNameCustomColor(value: String) = update(CseConfig.KEY_APP_NAME_CUSTOM_COLOR, value)

    fun setAppNameFontWeight(value: Int) = update(
        CseConfig.KEY_APP_NAME_FONT_WEIGHT,
        value.coerceIn(CseConfig.APP_NAME_FONT_WEIGHT_MIN, CseConfig.APP_NAME_FONT_WEIGHT_MAX)
    )

    fun setAppNameUseEnglish(value: Boolean) = update(CseConfig.KEY_APP_NAME_USE_ENGLISH, value)

    fun setAppNameFontName(value: String) = update(CseConfig.KEY_APP_NAME_FONT_NAME, value)

    fun setAppNameFontVersion(value: Long) = update(CseConfig.KEY_APP_NAME_FONT_VERSION, value)
    fun setChangeBgColorType(value: Int) = update(CseConfig.KEY_CHANGE_BG_COLOR_TYPE, value)
    fun setBgColorMode(value: Int) = update(CseConfig.KEY_BG_COLOR_MODE, value)

    /** 「跟随图标取色」背景染色浓度（0~100）。 */
    fun setIconBgTint(value: Int) = update(
        CseConfig.KEY_ICON_BG_TINT,
        value.coerceIn(CseConfig.ICON_BG_TINT_MIN, CseConfig.ICON_BG_TINT_MAX)
    )
    fun setCustomBgColor(value: String) = update(CseConfig.KEY_CUSTOM_BG_COLOR, value)
    fun setCustomBgColorNight(value: String) = update(CseConfig.KEY_CUSTOM_BG_COLOR_NIGHT, value)
    fun setEnableHotStartSplash(value: Boolean) =
        update(CseConfig.KEY_ENABLE_HOT_START_SPLASH, value)

    fun setMinSplashShowEnabled(value: Boolean) =
        update(CseConfig.KEY_MIN_SPLASH_SHOW_ENABLED, value)

    fun setMinSplashShowMs(value: Int) = update(
        CseConfig.KEY_MIN_SPLASH_SHOW_MS,
        value.coerceIn(CseConfig.MIN_SPLASH_SHOW_MS_MIN, CseConfig.MIN_SPLASH_SHOW_MS_MAX)
    )

    fun setExitAnimMode(value: Int) =
        update(CseConfig.KEY_EXIT_ANIM_MODE, CseConfig.normalizeExitMode(value))

    fun setExitParticleDurationMs(value: Int) =
        update(CseConfig.KEY_EXIT_PARTICLE_DURATION, CseConfig.normalizeExitDuration(value))

    /** 粒子退出动画 GPU 硬件位图开关（Hook 进程实时重读）。 */
    fun setExitParticleGpu(value: Boolean) =
        update(CseConfig.KEY_EXIT_PARTICLE_GPU, value)

    /** N. 写锁屏 PIN → M3E 键盘开关（Hook 进程实时重读）。 */
    fun setPinM3eEnabled(value: Boolean) =
        update(CseConfig.KEY_PIN_M3E_ENABLED, value)

    // ── 应用 UI 主题（纯本地状态，不同步 Hook 进程）──
    fun setUiTheme(value: Int) {
        repo.setInt(CseConfig.KEY_UI_THEME, value.coerceIn(CseConfig.UI_THEME_M3E, CseConfig.UI_THEME_COUI), syncRemote = false)
        _state.value = read()
    }

    fun setThemeColorPreset(value: Int) {
        repo.setInt(CseConfig.KEY_THEME_COLOR_PRESET, value, syncRemote = false)
        _state.value = read()
    }

    /** 写启动自动检查更新开关（纯本地偏好，不同步 Hook 进程）。 */
    fun setAutoCheckUpdate(value: Boolean) {
        repo.setBoolean(CseConfig.KEY_AUTO_CHECK_UPDATE, value, syncRemote = false)
        _state.value = read()
    }

    /** 标记启动引导已完成 / 重置为未完成（纯本地，不同步 Hook）。 */
    fun setSetupWizardDone(value: Boolean) {
        repo.setBoolean(CseConfig.KEY_SETUP_WIZARD_DONE, value, syncRemote = false)
        _state.value = read()
    }

    /**
     * 桌面图标开关属于纯本地状态（由 PackageManager 组件开关承担，
     * 无需同步到 Hook 进程）。
     */
    fun setShowLauncherIcon(value: Boolean) {
        repo.setBoolean(CseConfig.KEY_SHOW_LAUNCHER_ICON, value, syncRemote = false)
        _state.value = read()
    }

    /**
     * 备用桌面图标开关（仅持久化 UI 态；
     * 实际桌面切换见 LauncherIconController.setBackupIcon）。
     */
    fun setUseBackupIcon(value: Boolean) {
        repo.setBoolean(CseConfig.KEY_USE_BACKUP_ICON, value, syncRemote = false)
        _state.value = read()
    }

    private fun update(key: String, value: Boolean) {
        repo.setBoolean(key, value)
        _state.value = read()
        HookConfigRefreshCoordinator.schedule(appContext)
    }

    private fun update(key: String, value: Int) {
        repo.setInt(key, value)
        _state.value = read()
        HookConfigRefreshCoordinator.schedule(appContext)
    }

    private fun update(key: String, value: Long) {
        repo.setLong(key, value)
        _state.value = read()
        HookConfigRefreshCoordinator.schedule(appContext)
    }

    private fun update(key: String, value: String) {
        repo.setString(key, value)
        _state.value = read()
        HookConfigRefreshCoordinator.schedule(appContext)
    }
}
