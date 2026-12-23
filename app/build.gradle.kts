plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// 从 local.properties 或环境变量读配置：local.properties 不进版本库，密钥不会被提交
val localProps: Map<String, String> = rootProject.file("local.properties")
    .takeIf { it.exists() }
    ?.readLines()
    ?.mapNotNull { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) null
        else trimmed.substringBefore("=").trim() to trimmed.substringAfter("=").trim()
    }
    ?.toMap()
    ?: emptyMap()

fun secretProp(propKey: String, envKey: String = ""): String =
    localProps[propKey]?.takeIf { it.isNotEmpty() }
        ?: envKey.takeIf { it.isNotEmpty() }?.let { System.getenv(it)?.trim() }?.takeIf { it.isNotEmpty() }
        ?: ""

val tiandituTk: String = secretProp("tianditu.tk", "TIANDITU_TK")
val amapWebKey: String = secretProp("amap.web.key", "AMAP_WEB_KEY")

val releaseStorePath: String = secretProp("release.storeFile", "BIKE_KEYSTORE_PATH")
val releaseStorePassword: String = secretProp("release.storePassword", "BIKE_KEYSTORE_PASSWORD")
val releaseKeyAlias: String = secretProp("release.keyAlias", "BIKE_KEY_ALIAS")
val releaseKeyPassword: String = secretProp("release.keyPassword", "BIKE_KEY_PASSWORD")
val hasReleaseSigning: Boolean =
    releaseStorePath.isNotBlank() &&
        rootProject.file(releaseStorePath).exists() &&
        releaseStorePassword.isNotBlank() &&
        releaseKeyAlias.isNotBlank() &&
        releaseKeyPassword.isNotBlank()

android {
    namespace = "com.augists.bikecomputer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.augists.bikecomputer"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        resourceConfigurations += listOf("zh", "en")
        // 只保留手机使用的 ARM 架构：MapLibre 的原生库如果四种全打进去会让包体翻好几倍
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStorePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            // 分发包不嵌入开发者的地图密钥。
            buildConfigField("String", "TIANDITU_TK", "\"\"")
            buildConfigField("String", "AMAP_WEB_KEY", "\"\"")
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            buildConfigField("String", "TIANDITU_TK", "\"$tiandituTk\"")
            buildConfigField("String", "AMAP_WEB_KEY", "\"$amapWebKey\"")
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    lint {
        // lint 分析测试源码时会在 MapLibre/Robolectric 的类路径上崩溃（lint 自身的问题），
        // 测试代码由编译器和测试本身保证正确性
        checkTestSources = false
        abortOnError = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.navigation:navigation-compose:2.8.2")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.maplibre.gl:android-sdk:11.13.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

// The distribution check deliberately fails on a missing signed artifact.
tasks.register<Exec>("verifyRelease") {
    group = "verification"
    dependsOn("assembleRelease", "testDebugUnitTest", "lintRelease")
    workingDir(rootProject.projectDir)
    commandLine(System.getenv("PYTHON") ?: "python", "scripts/check-release.py")
    doFirst { check(hasReleaseSigning) { "Release signing must be configured before distribution" } }
}
