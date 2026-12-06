plugins {
    id("com.android.application")
    // AGP 9.0+ 内置 Kotlin 支持，必须移除 org.jetbrains.kotlin.android。
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.Nevkythera.ColorOSSplashScreenEvolution"
    compileSdk = 37
    // 离线沙箱内只安装了 36.0.0，显式指定避免 AGP 回落到默认的 35.0.0
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.Nevkythera.ColorOSSplashScreenEvolution"
        minSdk = 36
        targetSdk = 37
        versionCode = 553
        // v553：新增 JSON 配置导入 / 导出（关于页「配置管理」分组）。
        // v551：检查更新页右上角菜单改为「自动检查更新」开关（默认开，启动时静默检查，
        //       命中更新弹「稍后/前往更新」提醒），删除原调试入口；COUI 检查中按钮用
        //       无限进度圈（莫奈/中性色随深浅适配）替文字、大标题保持模块名不变。
        // v550：检查更新页去除顶栏遮罩/模糊；扫光改为显示即从 0 开始（无全局时钟）
        //       且过早返回的结果等满一轮再显示；更新内容文字列表不被圆角裁切、
        //       滚动容器上下边缘加渐变遮罩并给文字留白。
        // v549：检查更新页复用关于页视觉 —— COUI 接入 OS3 混色流光背景 + 大标题
        //       Logo Blend 混色；M3E 接入 Pixel 向导双几何图形。
        // v548：COUI 自绘总开关卡片统一左右边距并恢复关闭态普通卡片配色；
        //       COUI 大标题接入 Wear 风格跑马灯；同时纳入 M3E 密码盘冷重启可见性修复。
        // v547：更新内容接入异步扫光卡片 + 加载完成 500ms 淡入；失败/无说明统一文案。
        // v546：COUI 检查更新按钮默认态改为官方次要按钮透明亚克力材质；
        //       versionName 升级到 2.2.15，用于 GitHub Release 更新检测测试。
        // v545：COUI 检查更新按钮改用官方 Button + None 材质绕开材质 shader 崩溃；
        //       M3E 按钮颜色与透明度在所有状态保持不变。
        // v544：调试入口只模拟检测到更新，下载/安装统一由「更新应用」按钮触发；
        //       M3E 检查更新页顶栏直接渲染折叠态小标题栏，修正大标题停在半折叠位置。
        // v543：GitHub Release 更新说明接入检查更新页；右上角临时调试入口完整模拟
        //       检测 → 下载 → 安装；M3E 变形加载条与按钮 300ms 淡出。
        // v542：L6「禁止图标拉伸形变」三处强写降级，避免与外部「仿 iOS 倾斜应用窗口打开动画」冲突：
        //       TransformParams.E、isViewSupportAsync 改纯诊断；supportIconExtended 仅在非旋转场景强写。
        // v541：检查更新页重写（折叠顶栏 + 双主题高亮按压按钮）。
        // v537：修复跨 task 预返回收尾后黑屏（补回原生 scrim 淡出 + 延迟清理不强拆活跃色块）。
        // v536：重启菜单改用 COUI 原生 OverlayListDialog；修应用列表顶栏硬切模糊；
        //       恢复顶栏 action 按钮按压形变（屏蔽整栏 draggable）；应用列表行控件全量 COUI 化。
        //       v535：COUI 悬浮底栏随容器滚动显隐（复用原生 FloatingNavigationBar 的 visible）。
        versionName = "2.2.15"

        // 仅打包 arm64-v8a 原生库
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            // 开启 R8 收缩 + 混淆：把 material3/compose 等依赖的未用代码裁掉，
            // 体积从 ~43MB 压到 10MB 级别。proguard-rules.pro 已保留 libxposed 入口类。
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// M3E / Material 3 Expressive 版本基线：官方最新 alpha 线 1.6.0-alpha02。
// 这里只统一 androidx.compose.material3 下四个官方 M3E 构件，不触碰项目内
// com.materialkolor.* / ui.m3e.* / ui.widget.* 这些自建组件源码。
// 统一版本可避免 COUI 或其他传递依赖把 material3 拉回旧线，导致新组件缺失。
val m3eVersion = "1.6.0-alpha02"
val m3eModules = setOf(
    "material3",
    "material3-adaptive-navigation-suite",
    "material3-window-size-class",
    "material3-ripple",
)
configurations.all {
    resolutionStrategy.eachDependency {
        if (requested.group == "androidx.compose.material3" && requested.name in m3eModules) {
            useVersion(m3eVersion)
        }
    }
}

dependencies {
    // v553：ONextBox C17 引导页震动（RichTap HE 2.0）解析依赖。
    // 只用于把 .he 波形 JSON 解析成 IntArray 传给系统 RichTap，不引入插件。
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    // AOSP 版预测返回动画实现（纯 JVM 模块编译，内含移植的 CrossActivityBackAnimation）
    implementation(project(":hidden-api"))
    // LSPosed (libxposed) API 102 —— 仅编译期依赖，运行期由框架注入实现
    compileOnly("io.github.libxposed:api:102.0.0")
    // 模块设置界面侧的框架服务桥接：用于判定"模块是否已激活"
    // （XposedServiceHelper 绑定成功 = 已激活）、读写远程偏好。
    //
    //  - 102.0.0 的 AAR 元数据声明 minCompileSdk=37，而 AGP 8.13 上限是 36，
    //    直接依赖会报 "requires compile against version 37 or later"。
    //    已通过 gradle.properties 里的 android.experimental.disableCompileSdkChecks
    //    关闭该元数据校验——102 的字节码实际并未引用 API 37 的符号。
    //    若以后补装了 android-37 平台，可去掉该开关并改回 compileSdk 37。
    //  - 102 与 101 的 POM 都把 kotlin-stdlib 写死为 2.2.10（compile 作用域），
    //    其元数据版本 2.2.0 与工程使用的 Kotlin 2.0.21 编译器不兼容，
    //    会导致 "Module was compiled with an incompatible version of Kotlin"。
    //    因此显式 exclude —— 工程自身的 Kotlin 版本已由 kotlin-android 插件注入。
    implementation("io.github.libxposed:service:102.0.0") {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
    }

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    // v284：LifecycleResumeEffect —— 首页「作用域完整性检测」在回到前台时刷新
    // （用户在 LSPosed 管理器里补完作用域再返回 App，卡片应立即反映新状态）。
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.activity:activity-compose:1.10.1")

    // 应用内语言切换（AppCompatDelegate.setApplicationLocales）。
    //
    //   本模块的 Activity 并不继承 AppCompatActivity（用的是 ComponentActivity +
    //   Compose 原生主题），所以 appcompat 不参与界面渲染，不会有主题冲突。
    //   若以后要换成纯 AndroidX 方案，可改用
    //   `androidx.core:core` 的 LocaleManagerCompat + 手动 recreate。
    implementation("androidx.appcompat:appcompat:1.7.1")

    // 图标取色（从图标提取主色做背景色）—— 与 RestoreSplashScreen 一致
    implementation("androidx.palette:palette-ktx:1.0.0")

    // 导航 + 共享元素过渡动画（MCGA 式页面跳转）
    implementation("androidx.navigation:navigation-compose:2.9.6")

    // M3E 顶栏/底栏玻璃模糊：haze（MCGA 同款逐层渐变模糊）。
    //   haze 主库提供 hazeSource / hazeEffect / rememberHazeState；
    //   haze-blur 提供 blurEffect DSL + HazeBlurStyle / HazeProgressive。
    //   2.0.0-alpha03 用 Kotlin 2.3.21 编译（元数据 2.3.0），本工程 Kotlin 2.4.10 可向下读，
    //   依赖 Compose 1.11.1，低于本工程 1.13.0-alpha03 —— 已通过 releaseRuntimeClasspath 解析验证。
    //   实现见 TopBarHazeBlur.kt / LargeTitlePage.kt（M3E 分支）。
    implementation("dev.chrisbanes.haze:haze:2.0.0-alpha03")
    implementation("dev.chrisbanes.haze:haze-blur:2.0.0-alpha03")

    // 顶栏 / 底栏实时玻璃模糊：miuix-blur 的「记录端 LayerBackdrop + 采样端 drawBackdrop」。
    //   ⚠️ 保留给尚未迁移的调用点（底栏 barBlurEffect 等）；M3E 顶栏已迁到 haze。
    //   ⚠️ 版本不能随便抬：0.9.2 起是用 Kotlin 2.4.0 编的，元数据版本超出了本工程
    //   Kotlin 2.2.0 能读的上限（其上限是 2.3.0），编译会报 “incompatible version of
    //   Kotlin”。0.9.1 用的是 Kotlin 2.3.21（元数据 2.3.0），可直接用。
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.1")

    // 背景自定义颜色选择器（MCGA 同款）
    implementation("com.github.skydoves:colorpicker-compose:1.1.2")

    // ===================== COUI 17（主题 B：ColorOS 17 风格）=====================
    // KMP→androidx 坐标映射在本工程已有先例（miuix-blur-android），可直接使用。
    // 2.1.0 = ColorOS 17 设计；其色通过桥接映射给现有 M3E 组件，外观页用 COUI 原生组件。
    val coui = "2.1.0"
    implementation("io.github.suqi8.coui.kmp:coui-ui-android:$coui") {
        // 工程已源码 vendoring material-kolor 6.0.0（包名 com.materialkolor.*）。
        // COUI 传递的 material-color-utilities 5.0.0 存在同类名冲突风险，先排除；
        // 若 Monet 模式运行期报 NoClassDefFoundError 再去掉 exclude。
        exclude(group = "com.materialkolor", module = "material-color-utilities")
    }
    // Preference 系列是独立模块：外观页用到 PreferenceCategory/Card/*Preference，
    // 显式声明，避免 coui-ui 未传递导致编译找不到类。
    implementation("io.github.suqi8.coui.kmp:coui-preference-android:$coui") {
        exclude(group = "com.materialkolor", module = "material-color-utilities")
    }
    // v522：COUI 内部模糊引擎（coui-blur）。COUI 原生控件（FloatingNavigationBar /
    // SegmentButton / SearchBar / ListPopup / Dialog）的完整材质与动效依赖
    // LocalMaterialBackdrop / LocalPopupMaterialBlur 两个 provider；本模块用 coui-blur
    // 记录页面内容并实现这两个 provider，从而让所有 COUI 控件拿到 ColorOS 17 原生模糊。
    // 项目专为 ColorOS 17 设计，统一走 COUI 内部方案（不再使用 OPPO 私有 API 反射）。
    implementation("io.github.suqi8.coui.kmp:coui-blur-android:$coui") {
        exclude(group = "com.materialkolor", module = "material-color-utilities")
    }
    // COUI 原生 FloatingNavigationBarItem 只接受 ImageVector；coui-icons 提供 ColorOS 17
    // 官方 Home/Settings/Info 矢量图标（COUIIcons.Home 等），保证导航栏观感与系统一致。
    implementation("io.github.suqi8.coui.kmp:coui-icons-android:$coui") {
        exclude(group = "com.materialkolor", module = "material-color-utilities")
    }

    // v525：COUI 的 OverlayDialog / OverlayDropdownPopup 内部用 NavigationBackHandler，
    // 需要 LocalNavigationEventDispatcherOwner。COUI 2.1.0 只以 runtime scope 传递
    // navigationevent-compose，编译期 classpath 不可见，这里显式声明（版本与 COUI 对齐）。
    implementation("androidx.navigationevent:navigationevent-compose:1.1.2")

    // Jetpack Compose —— 不使用 compose-bom。
    //
    // 原因：compose-bom 2025.10.00 对 material3 施加了 `strictly 1.4.0` 约束，
    // 会把任何显式指定的 alpha 版本强制解析回 1.4.0；而 material3 1.4.0 正式版
    // 把 MaterialExpressiveTheme / MotionScheme / expressiveXxxColorScheme /
    // ExperimentalMaterial3ExpressiveApi 全部标为 internal，模块侧无法引用。
    // 因此这里放弃 BOM，逐项显式固定版本。
    // material3 1.6.0-alpha02 对应 Compose UI 1.13.0-alpha03 / graphics-shapes 1.1.0。
    // 显式对齐，避免旧 UI 版本与新 M3E 组件混用。
    val composeUi = "1.13.0-alpha03"
    val graphicsShapes = "1.1.0"
    implementation("androidx.compose.material3:material3:$m3eVersion")
    implementation("androidx.compose.material3:material3-adaptive-navigation-suite:$m3eVersion")
    implementation("androidx.compose.material3:material3-window-size-class:$m3eVersion")
    implementation("androidx.compose.material3:material3-ripple:$m3eVersion")
    implementation("androidx.compose.ui:ui:$composeUi")
    implementation("androidx.compose.ui:ui-graphics:$composeUi")
    // MD3E 加载指示器的官方形状库（RoundedPolygon / Morph / MaterialShapes）。
    // material3 1.6.0-alpha02 起需要 1.1.0；这里显式声明以便直接 import 使用官方形状。
    implementation("androidx.graphics:graphics-shapes:$graphicsShapes")
    implementation("androidx.compose.ui:ui-tooling-preview:$composeUi")
    debugImplementation("androidx.compose.ui:ui-tooling:$composeUi")

    // M3E 配色引擎：复刻 Amalor 所使用的 material-kolor（Material 3 Expressive 动态配色）。
    //
    //   工具链已升到 **Kotlin 2.4.10**（见根目录 build.gradle.kts），取色引擎随之切到
    //   **material-kolor 6.0.0** —— 6.0 起库拆成多模块，仍沿用**源码 vendoring**方式引入，
    //   避免预编译 AAR 反向拉入 material3 1.12（要求 AGP 9.1）打乱本工程的版本锁定：
    //     · material-color-utilities 6.0.0 —— 取色引擎（由 Google 上游 Kotlin 源码生成），
    //       含 SPEC_2021 / SPEC_2025 / **SPEC_2026** 三档 ColorSpec；
    //     · material-kolor-core 6.0.0      —— PaletteStyle、MaterialKolors 等（不含 material3）；
    //     · material-kolor-material3 6.0.0 —— dynamicColorScheme / DynamicMaterialExpressiveTheme。
    //   三者以 `com.materialkolor` 包名整棵放入 app/src/main/java/com/materialkolor/，
    //   由工程自身的 Kotlin 2.4.10 + Compose 1.9.3 编译。AppTheme 当前使用 SPEC_2026。
    //
    //   vendoring 时做的两处裁剪（否则无法在本工程编译）：
    //     · 删除 `dev.drewhamilton.poko.Poko` 注解（7 个文件）—— 只是给 data class 生成
    //       equals/hashCode，编译期注解，去掉后语义不变；
    //     · 删除 `serialization/` 子模块 —— 依赖 kotlinx.serialization，本工程未引入也未使用。
    //
    // 引擎的纯-Kotlin 运行时依赖（保持库完整、未用控件可编译）：
    //   colormath：ktx/Color.kt 与 internal/ColorMath.kt 用于 HSL/RGB/LAB 互转。
    //   排除其 kotlin-stdlib，改由工程自有 Kotlin 版本提供。
    implementation("com.github.ajalt.colormath:colormath-jvm:3.6.1") {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
    }

    // v317：纯 JVM 单测（只有用到无 Android 依赖的工具类）
    // —— SqliteRawReader 全靠手写的位运算去读 LSPosed 的模块库，必须对着
    //    真实 SQLite 产物在单测里验证，否则错一个字节就是静默失效。
    testImplementation("junit:junit:4.13.2")
}

