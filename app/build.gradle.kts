plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.molidx"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.molidx"
        minSdk = 26
        targetSdk = 35
        versionCode = 24
        versionName = "1.6.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        resourceConfigurations += listOf("zh-rCN", "en")
        // 瘦身：真机几乎全是 arm64，仅保留 arm64-v8a + armeabi-v7a，剔除 x86/x86_64 的 ~21MB OCR so
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            // 不用 shrinkResources：Compose painterResource 动态引用会被误删（立绘/通知图标）
            isShrinkResources = false
            // 用 debug 签名，产出的瘦身版可直接安装（无需额外 keystore）
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
            excludes += "META-INF/*.kotlin_module"
            excludes += "kotlin/**"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")

    // 本地加密存储 API Key
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    // JSON 序列化（卡片库）
    implementation("com.google.code.gson:gson:2.11.0")
    // 协程
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // 本地中文离线 OCR（不上传整图）
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    // 单元测试在 JVM 上运行，需真实 org.json 实现（android.jar 中的 stub 会抛异常）
    testImplementation("org.json:json:20240303")
}
