import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.candy.tick"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "io.candy.tick"
        minSdk = 29
        targetSdk = 37
        versionCode = 28
        versionName = "0.9.0-beta.12"
    }

    // 正式签名（keystore.properties 不入库，本地读取；走 providers.fileContents 保证 Configuration Cache 感知变更，
    // 逐行原样拆分以避免 Properties.load 转义 Windows 路径或密码中的反斜杠）
    val ksContent = providers.fileContents(rootProject.layout.projectDirectory.file("keystore.properties"))
        .asText
        .orNull
    val ksMap = ksContent?.lineSequence()
        ?.filter { line ->
            val trimmed = line.trimStart()
            trimmed.isNotEmpty() && !trimmed.startsWith("#") && !trimmed.startsWith("!") && line.contains('=')
        }
        ?.associate { line ->
            val idx = line.indexOf('=')
            line.substring(0, idx).trim() to line.substring(idx + 1)
        }
        .orEmpty()
    val ksPath = ksMap["storeFile"]?.trim()?.takeIf { it.isNotEmpty() }
    if (ksContent != null) {
        require(ksPath != null) { "keystore.properties exists but 'storeFile' is missing or blank" }
        val resolvedKeystore = rootProject.file(ksPath)
        require(resolvedKeystore.isFile) { "Release keystore not found at: ${resolvedKeystore.path}" }
    }
    val ksPass = ksMap["storePassword"] ?: ""
    val ksAlias = ksMap["keyAlias"]?.trim() ?: ""
    val ksKeyPass = ksMap["keyPassword"] ?: ""

    signingConfigs {
        create("release") {
            if (ksPath != null) {
                storeFile = rootProject.file(ksPath)
                storePassword = ksPass
                keyAlias = ksAlias
                keyPassword = ksKeyPass
            }
        }
    }

    buildTypes {
        release {
            // Optional identifier for locally shared builds, visible in Android's app info.
            versionNameSuffix = providers.gradleProperty("candyTickBuildLabel").orNull?.let { "+$it" }
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo {
                include = false
            }
            // 真机双架构；x86/x86_64 仅供模拟器，release 不带（debug 不受限）
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
            if (ksPath != null) signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        // 本地快速验收包：复用正式签名、包名与非调试态（可直接覆盖正式版且保持正式版流畅度），
        // 关闭 R8 混淆与资源裁剪省去数分钟构建耗时；正式发布仍走 assembleRelease
        create("localRelease") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // 仅通过 GitHub Release 分发 APK（不走 Play App Bundle 语言分包，且主动裁剪 x86/x86_64 ABI）；
        // mipmap-xxxhdpi 刻意保留 384×384 超采样三套位图以防高分屏主题引擎兜底采样发糊（见 DESIGN.md §6.1）
        disable += setOf(
            "AppBundleLocaleChanges",
            "ChromeOsAbiSupport",
            "IconDipSize",
            "IconDuplicates",
        )
    }

    buildFeatures {
        compose = true
    }

    dependenciesInfo {
        // 通过 GitHub Release 分发，不向 APK/AAB 写入 Google Play 专属加密依赖元数据
        includeInApk = false
        includeInBundle = false
    }

    androidResources {
        // 应用内只维护中英两语，裁掉依赖库携带的其他语言资源
        localeFilters += listOf("zh", "en")
        // OkHttp 公共域名后缀库（132KB）：不用 Cookie 纯冗余；OkHttp 惰性加载缺失时静默降级。
        // jar 内 assets 不走 packaging.resources，须在 aapt 资产合并层忽略（保留 aapt 默认排除串）
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:<dir>_*:!CVS:!thumbs.db:!picasa.ini:!*~:!PublicSuffixDatabase.list"
    }

    packaging {
        dex {
            // GitHub Release 直接分发 APK，开启 dex 压缩可减半下载体积（~4MB → ~2MB）
            useLegacyPackaging = true
        }
        resources {
            // 仅剔除构建与调试期元数据，保留所有开源 LICENSE / NOTICE 合规声明
            excludes += setOf(
                "DebugProbesKt.bin",
                "META-INF/*.version",
                "META-INF/*.kotlin_module",
                "kotlin/**",
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)

    implementation(libs.miuix.ui)
    // 更新日志 Markdown 解析（GFM 表格/删除线/自动链接）——ReleaseNotes 渲染内核
    implementation(libs.commonmark)
    implementation(libs.commonmark.gfm.tables)
    implementation(libs.commonmark.gfm.strikethrough)
    implementation(libs.commonmark.autolink)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)

    implementation(libs.okhttp)
    implementation(libs.jbcrypt)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// localRelease 为本地快速验收包，跳过发布级 lintVital 分析以提速（正式发布仍由 assembleRelease 与 CI 的 lintDebug 兜底）
tasks.configureEach {
    if (name.contains("lintVital", ignoreCase = true) && name.contains("LocalRelease")) {
        enabled = false
    }
}
