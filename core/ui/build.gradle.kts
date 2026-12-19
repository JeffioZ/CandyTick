import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.candy.tick.core.ui"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        minSdk = 29
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("config/compose-stability.conf"))
}

dependencies {
    api(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    api(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.bundles.miuix)
    api(libs.markdown.renderer)
    api(libs.markdown.renderer.coil3)
    api(libs.coil.compose)
    api(libs.coil.network.okhttp)
    api(libs.coil.svg)
    api(libs.coil.gif)
    api(libs.okhttp)
    testImplementation(libs.junit)
}
