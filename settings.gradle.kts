pluginManagement {
    repositories {
        // 首选官方中央仓库；腾讯云代理对个别构件（如 libxposed interface）元数据解析失败，作兜底
        maven("https://repo1.maven.org/maven2/")
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://repo1.maven.org/maven2/")
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
    }
}

rootProject.name = "CSE"
include(":app")
include(":hidden-api")
include(":shell-stubs")
