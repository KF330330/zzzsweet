// 仓库顺序按环境区分：
//  - 本地（国内）：阿里云镜像优先，dl.google.com 在国内不可达，官方源仅兜底；
//  - CI（GitHub runner 在海外）：maven.aliyun.com 从海外 runner 不可达/抽风，会导致插件无法解析
//    （实测 v1.3.0 首发 build-android 因 KSP 插件 com.google.devtools.ksp:2.1.0-1.0.29 解析失败），
//    所以 CI 上直接走官方源（gradlePluginPortal/google/mavenCentral），不挂阿里云镜像。
// GitHub Actions 自动注入 CI=true。（pluginManagement 必须是 settings 文件首个语句，
// 不能在其前面声明顶层 val，故在各块内联读取 CI 环境变量。）
pluginManagement {
    repositories {
        if (System.getenv("CI") == "true") {
            gradlePluginPortal()
            google()
            mavenCentral()
        } else {
            maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/central") }
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (System.getenv("CI") == "true") {
            google()
            mavenCentral()
            gradlePluginPortal()
        } else {
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/central") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
            google()
            mavenCentral()
        }
    }
}

rootProject.name = "ZzzSweet"
include(":app")
