plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 版本号唯一来源：仓库根的 VERSION（scripts/bump-version.sh 维护）。
// gradle 直接从文件派生，所以 APK 的 versionName/versionCode 不会和 VERSION 漂移；
// 改版本只需跑脚本（它同时同步 daemon/Cargo.toml 与 module/module.prop）。
// Miuix (HyperOS) 版本：既供依赖用，也注入 BuildConfig 供「关于」页显示技术栈，
// 避免升级后页面上写着旧版本号。
val miuixVersion = "0.9.5-rc04"

val appVersionName: String = rootProject.file("../VERSION").readText().trim()
val appVersionCode: Int = appVersionName.split(".").let { parts ->
    require(parts.size == 3) { "VERSION 必须是 X.Y.Z，实际: $appVersionName" }
    val (major, minor, patch) = parts.map { it.trim().toInt() }
    require(major < 100 && minor < 100 && patch < 100) {
        "VERSION 每段必须 < 100（versionCode 段位编码），实际: $appVersionName"
    }
    major * 10_000 + minor * 100 + patch
}

android {
    namespace = "cn.traeclock.manager"
    compileSdk = 37

    defaultConfig {
        applicationId = "cn.traeclock.manager"
        buildConfigField("String", "MIUIX_VERSION", "\"$miuixVersion\"")
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        // 技术栈版本要能显示在「关于」页，且不能手写死（否则升级就漂移）
        buildConfig = true
    }
}

dependencies {
    // miuix 的 Window/Overlay 弹层走 androidx.navigationevent 的
    // NavigationBackHandler，其 dispatcher owner 由 ComponentActivity >= 1.13 安装
    // （旧 1.9.2 未安装 → 打开 sheet 崩 "No NavigationEventDispatcher was provided"）。
    // navigationevent 版本跟随 miuix 0.9.5-rc04 的 POM（1.2.0），低版本会缺新 API。
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.navigationevent:navigationevent-compose:1.2.0")
    // pinned (no BOM): backdrop 1.0.6 is compiled against compose-ui 1.10.3 and
    // needs a runtime >= that; the old BOM 2024.09.02 pinned ui 1.7.x which
    // broke its GraphicsLayer-based backdrop sampling
    // Compose Multiplatform 1.13.0（miuix 0.9.5-rc04 的编译基线）对应 androidx compose 1.13.0
    val composeVersion = "1.13.0"
    implementation("androidx.compose.ui:ui:$composeVersion")
    implementation("androidx.compose.ui:ui-tooling-preview:$composeVersion")
    implementation("androidx.compose.foundation:foundation:$composeVersion")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")
    // Miuix (HyperOS design) — replaces the Material chrome layer (0.9.5 RC)
    // 0.9.5-rc03 起 miuix-icons 被移除，图标改为可变符号库 miuix-icons-symbol
    // （MiuixIcons.Symbol.* + top.yukonga.miuix.kmp.symbol.Symbol 渲染）。
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:$miuixVersion")
    // 图标：可变符号库（MiuixIcons.Symbol.* + Symbol 渲染）；背景采样：miuix-blur
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:$miuixVersion")
    // 0.9.5 起 RuntimeShader / isRuntimeShaderSupported / EdgeStroke 等渲染原语在 material
    implementation("top.yukonga.miuix.kmp:miuix-material-android:$miuixVersion")
    // 视觉效果改由 miuix 自己提供：miuix-glass 的 GlassTopAppBar / GlassNavigationBar /
    // Modifier.glass(panel)（内部即 miuix-material 的玻璃材质 + 描边），不再自绘 shader。
    implementation("top.yukonga.miuix.kmp:miuix-glass-android:$miuixVersion")
    implementation("com.github.topjohnwu.libsu:core:5.2.2")
    implementation("com.github.topjohnwu.libsu:service:5.2.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.code.gson:gson:2.11.0")
    debugImplementation("androidx.compose.ui:ui-tooling:$composeVersion")
}
