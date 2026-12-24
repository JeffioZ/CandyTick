// AGP 9 内置 Kotlin：默认捆绑的 KGP 版本较低，通过 buildscript classpath
// 上探到 [versions.kotlin]（buildscript 块读不到 version catalog，改动时两处同步）
buildscript {
    repositories {
        // CI 环境优先走 Google 官方镜像；排除仅存于 Google Maven 的 Android/AndroidX 插件坐标，
        // 避免解析 plugins 块时对 repo.maven.apache.org 发起无效探测触发 429 限流
        if (System.getenv("CI").equals("true", ignoreCase = true)) {
            maven("https://maven-central.storage-download.googleapis.com/maven2/") {
                content {
                    excludeGroupByRegex("com\\.android.*")
                    excludeGroupByRegex("androidx.*")
                }
            }
        }
        mavenCentral {
            content {
                excludeGroupByRegex("com\\.android.*")
                excludeGroupByRegex("androidx.*")
            }
        }
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

// 防止 Dependabot 或手动改版本时漏同步 buildscript 与 libs.versions.toml 中的 Kotlin 版本
val buildscriptKgpVersion = buildscript.configurations.getByName("classpath").dependencies
    .firstOrNull { it.group == "org.jetbrains.kotlin" && it.name == "kotlin-gradle-plugin" }
    ?.version
val catalogKotlinVersion = libs.versions.kotlin.get()
check(buildscriptKgpVersion == catalogKotlinVersion) {
    "build.gradle.kts kotlin-gradle-plugin ($buildscriptKgpVersion) must match libs.versions.toml kotlin ($catalogKotlinVersion)"
}
