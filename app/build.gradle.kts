import org.gradle.api.DefaultTask
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.androidx.baselineprofile)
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
        versionCode = 40
        versionName = "2.1.1"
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
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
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

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                providers.systemProperty("robolectric.dependency.repo.url").orNull
                    ?.takeIf { it.isNotBlank() }
                    ?.let { test.systemProperty("robolectric.dependency.repo.url", it) }
            }
        }
    }

    dependenciesInfo {
        // 通过 GitHub Release 分发，不向 APK/AAB 写入 Google Play 专属加密依赖元数据
        includeInApk = false
        includeInBundle = false
    }

    androidResources {
        // 应用内维护简中/繁中/日/韩/英五语，裁掉依赖库携带的其他语言资源
        localeFilters += listOf("zh", "b+zh+Hant", "zh-rTW", "zh-rHK", "ja", "ko", "en")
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
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:network"))
    implementation(project(":core:download"))
    implementation(project(":core:ui"))
    implementation(project(":feature:repos"))
    implementation(project(":feature:store"))
    implementation(project(":feature:inspect"))

    implementation(libs.androidx.annotation)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    baselineProfile(project(":baselineprofile"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)

    implementation(libs.bundles.miuix)
    // 全应用 Markdown 渲染（README + 更新日志）及 Coil 3 图片 / SVG / 动图解码
    implementation(libs.markdown.renderer)
    implementation(libs.markdown.renderer.coil3)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)
    implementation(libs.coil.gif)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

baselineProfile {
    // 打包期结合 startup-prof.txt 优化 DEX 布局（启动类集中到主 DEX）；平时构建不自动拉起模拟器采样
    dexLayoutOptimization = true
    automaticGenerationDuringBuild = false
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("config/compose-stability.conf"))
}

// localRelease 为本地快速验收包，跳过发布级 lintVital 分析以提速（正式发布仍由 assembleRelease 与 CI 的 lintDebug 兜底）
tasks.configureEach {
    if (name.contains("lintVital", ignoreCase = true) && name.contains("LocalRelease")) {
        enabled = false
    }
}

// ── 编译号（方案 1B）：主号 = Git 提交数，本地打包按当前 commit 自增子号（换 commit 归零） ──
abstract class GenerateBuildNumberTask : DefaultTask() {
    @get:Internal
    abstract val repoDir: DirectoryProperty

    @get:Internal
    abstract val localSeqFile: RegularFileProperty

    @get:Input
    abstract val ciBuild: Property<Boolean>

    @get:Input
    abstract val tagRelease: Property<Boolean>

    @get:Input
    @get:Optional
    abstract val ciRunNumber: Property<String>

    @get:Input
    abstract val incrementLocalSeq: Property<Boolean>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    private fun runGit(vararg args: String): String? = runCatching {
        val nullDevice = if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) "NUL" else "/dev/null"
        val process = ProcessBuilder(listOf("git", "-c", "safe.directory=*") + args)
            .directory(repoDir.get().asFile)
            .apply {
                // 隔离全局/系统 gitconfig，避免受限环境读取用户主目录配置失败
                environment()["GIT_CONFIG_GLOBAL"] = nullDevice
                environment()["GIT_CONFIG_NOSYSTEM"] = "1"
            }
            .redirectErrorStream(true)
            .start()
        val out = process.inputStream.bufferedReader().readText().trim()
        if (process.waitFor() == 0 && out.isNotEmpty()) out else null
    }.getOrNull()

    private fun resolveBuildNumber(): String {
        val count = runGit("rev-list", "--count", "HEAD")?.takeIf { it.all(Char::isDigit) } ?: return ""
        if (ciBuild.get()) {
            if (tagRelease.get()) return count
            val runNumber = ciRunNumber.orNull?.trim()?.takeIf { it.isNotEmpty() }
            return if (runNumber != null) "$count·ci$runNumber" else count
        }
        val headSha = runGit("rev-parse", "HEAD") ?: return count
        val seqFile = localSeqFile.get().asFile
        val nextSeq = synchronized(LOCAL_SEQ_LOCK) {
            val existing = if (seqFile.isFile) {
                val parts = seqFile.readText().trim().split(Regex("\\s+"))
                if (parts.size >= 2 && parts[0] == headSha) {
                    parts[1].toIntOrNull()?.takeIf { it > 0 } ?: 0
                } else {
                    0
                }
            } else {
                0
            }
            if (incrementLocalSeq.get()) {
                val incremented = existing + 1
                seqFile.parentFile?.mkdirs()
                seqFile.writeText("$headSha $incremented\n")
                incremented
            } else {
                existing
            }
        }
        return if (nextSeq > 0) "$count.$nextSeq" else count
    }

    @TaskAction
    fun generate() {
        val buildNumber = resolveBuildNumber()
        val escaped = buildNumber
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        val content = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string name="app_build_number" translatable="false">$escaped</string>
            </resources>
        """.trimIndent() + "\n"
        val outFile = outputDir.get().asFile.resolve("values/build_number.xml")
        if (outFile.isFile && outFile.readText() == content) return
        outFile.parentFile.mkdirs()
        outFile.writeText(content)
    }

    companion object {
        private val LOCAL_SEQ_LOCK = Any()
    }
}

// ── 开源许可依赖版本自动注入：构建期从 runtimeClasspath 解析真实版本，避免手写漂移 ──
abstract class GenerateDependencyVersionsTask : DefaultTask() {
    @get:Input
    abstract val composeBomVersion: Property<String>

    @get:Input
    abstract val resolvedVersions: MapProperty<String, String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val versions = resolvedVersions.get()
        fun pick(vararg coordinates: String): String =
            coordinates.firstNotNullOfOrNull { versions[it]?.takeIf(String::isNotBlank) }.orEmpty()

        fun escape(raw: String): String = raw
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")

        val entries = linkedMapOf(
            "COMPOSE_BOM" to composeBomVersion.get().trim(),
            "ANDROIDX_CORE_KTX" to pick("androidx.core:core-ktx"),
            "ANDROIDX_ACTIVITY_COMPOSE" to pick("androidx.activity:activity-compose"),
            "ANDROIDX_LIFECYCLE" to pick(
                "androidx.lifecycle:lifecycle-runtime-compose",
                "androidx.lifecycle:lifecycle-runtime-compose-android",
                "androidx.lifecycle:lifecycle-viewmodel-compose",
            ),
            "ANDROIDX_SPLASHSCREEN" to pick("androidx.core:core-splashscreen"),
            "ANDROIDX_PROFILEINSTALLER" to pick("androidx.profileinstaller:profileinstaller"),
            "ANDROIDX_ANNOTATION" to pick(
                "androidx.annotation:annotation",
                "androidx.annotation:annotation-jvm",
            ),
            "ANDROIDSVG" to pick("com.caverock:androidsvg-aar"),
            "COIL" to pick(
                "io.coil-kt.coil3:coil-compose",
                "io.coil-kt.coil3:coil-compose-android",
                "io.coil-kt.coil3:coil-core",
            ),
            "MARKDOWN" to pick(
                "com.mikepenz:multiplatform-markdown-renderer",
                "com.mikepenz:multiplatform-markdown-renderer-android",
            ),
            "JBCRYPT" to pick("org.mindrot:jbcrypt"),
            "KOTLIN" to pick("org.jetbrains.kotlin:kotlin-stdlib"),
            "KOTLINX_COROUTINES" to pick(
                "org.jetbrains.kotlinx:kotlinx-coroutines-android",
                "org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm",
                "org.jetbrains.kotlinx:kotlinx-coroutines-core",
            ),
            "KOTLINX_SERIALIZATION" to pick(
                "org.jetbrains.kotlinx:kotlinx-serialization-json",
                "org.jetbrains.kotlinx:kotlinx-serialization-json-jvm",
            ),
            "MIUIX" to pick(
                "top.yukonga.miuix.kmp:miuix-ui",
                "top.yukonga.miuix.kmp:miuix-ui-android",
            ),
            "OKHTTP" to pick(
                "com.squareup.okhttp3:okhttp",
                "com.squareup.okhttp3:okhttp-android",
                "com.squareup.okhttp3:okhttp-jvm",
            ),
            "OKIO" to pick(
                "com.squareup.okio:okio",
                "com.squareup.okio:okio-jvm",
            ),
        )

        val content = buildString {
            appendLine("package io.candy.tick.ui.settings")
            appendLine()
            appendLine("internal object GeneratedDependencyVersions {")
            entries.forEach { (key, value) ->
                appendLine("    const val $key: String = \"${escape(value)}\"")
            }
            appendLine("}")
        }

        val outFile = outputDir.get().asFile.resolve("io/candy/tick/ui/settings/GeneratedDependencyVersions.kt")
        if (outFile.isFile && outFile.readText() == content) return
        outFile.parentFile.mkdirs()
        outFile.writeText(content)
    }
}

fun collectResolvedModuleVersions(root: ResolvedComponentResult): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    val visited = HashSet<String>()
    val queue = ArrayDeque<ResolvedComponentResult>()
    queue.add(root)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        val id = current.id
        val key = id.displayName
        if (!visited.add(key)) continue
        if (id is ModuleComponentIdentifier && id.version.isNotBlank()) {
            result.putIfAbsent("${id.group}:${id.module}", id.version)
        }
        current.dependencies.forEach { dep ->
            if (dep is org.gradle.api.artifacts.result.ResolvedDependencyResult) {
                queue.add(dep.selected)
            }
        }
    }
    return result
}

val isPackagingInvocation = gradle.startParameter.taskNames.any { taskName ->
    val simple = taskName.substringAfterLast(':')
    simple.equals("build", ignoreCase = true) ||
        simple.startsWith("assemble", ignoreCase = true) ||
        simple.startsWith("bundle", ignoreCase = true) ||
        simple.startsWith("install", ignoreCase = true)
}

androidComponents {
    finalizeDsl { ext ->
        // Baseline Profile 采样 / Benchmark 变体需支持 x86_64 模拟器安装，解除从 release 继承的双 ARM ABI 限制
        ext.buildTypes.forEach { bt ->
            if (bt.name.startsWith("nonMinified") || bt.name.startsWith("benchmark")) {
                bt.ndk.abiFilters.clear()
            }
        }
    }

    onVariants { variant ->
        val capName = variant.name.replaceFirstChar { it.uppercaseChar() }
        val genTask = tasks.register<GenerateBuildNumberTask>("generate${capName}BuildNumber") {
            repoDir.set(rootProject.layout.projectDirectory)
            localSeqFile.set(rootProject.layout.projectDirectory.file(".gradle/local-build-seq.txt"))
            ciBuild.set(providers.environmentVariable("GITHUB_ACTIONS").map { it.equals("true", ignoreCase = true) }.orElse(false))
            tagRelease.set(providers.environmentVariable("GITHUB_REF_TYPE").map { it == "tag" }.orElse(false))
            ciRunNumber.set(providers.environmentVariable("GITHUB_RUN_NUMBER"))
            incrementLocalSeq.set(isPackagingInvocation)
            outputs.upToDateWhen { false }
            outputs.cacheIf { false }
        }
        variant.sources.res?.addGeneratedSourceDirectory(genTask, GenerateBuildNumberTask::outputDir)

        val genVersionsTask = tasks.register<GenerateDependencyVersionsTask>("generate${capName}DependencyVersions") {
            composeBomVersion.set(libs.versions.composeBom)
            resolvedVersions.set(
                variant.runtimeConfiguration.incoming.resolutionResult.rootComponent.map(::collectResolvedModuleVersions),
            )
        }
        variant.sources.kotlin?.addGeneratedSourceDirectory(genVersionsTask, GenerateDependencyVersionsTask::outputDir)
    }
}
