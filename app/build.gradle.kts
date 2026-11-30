plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.waytrace.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.waytrace.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.3.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        debug {
            // 严格保持 applicationId / versionName 与需求一致，不追加 .debug 后缀
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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

    // assets 里带了 26MB 的 ChinaGeoJSON，禁止压缩可避免 CI 端 aapt2 反复解压耗时
    androidResources {
        noCompress += listOf("json", "sqlite", "db", "heic")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // 地图：osmdroid + 高德标准瓦片（免 Key），封装在 MapComposable 内，后续可替换官方 SDK
    implementation("org.osmdroid:osmdroid-android:6.1.18")

    // LZFSE 解码：读取 iOS 备份里 points_data 的压缩块（纯 JVM 实现，Apache-2.0）
    implementation("org.radarbase:lzfse-decode:0.1.1")

    // PAT 等同步凭据：EncryptedSharedPreferences（不可用时由 SecurePrefs 降级到普通 SharedPreferences）
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
