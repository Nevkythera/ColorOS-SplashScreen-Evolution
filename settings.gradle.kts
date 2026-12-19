pluginManagement {
    repositories {
        // 首选官方中央仓库；腾讯云代理对个别构件（如 libxposed interface）元数据解析失败，作兜底
        maven("https://repo1.maven.org/maven2/")
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        // Vendored COUI 与 Navigation3 依赖来自 Google Maven（compose-bom / navigation3 / navigationevent）
        google()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://repo1.maven.org/maven2/")
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        google()
    }
}

rootProject.name = "CSE"
include(":app")
include(":hidden-api")
include(":shell-stubs")

// Vendored COUI 2.3.0 源码模块（与 NevaX 同源），供主题与导航转场使用。
listOf("core", "shader", "squircle", "ui", "preference", "icons", "blur")
    .forEach { component ->
        val module = "coui-$component"
        include(":$module")
        project(":$module").projectDir = file("third_party/coui/$module")
    }
