import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildNumber = (System.getenv("BV_BUILD") ?: System.getenv("GITHUB_RUN_NUMBER"))?.toIntOrNull() ?: 1

android {
    namespace = "com.mhmmtbg.browseview"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mhmmtbg.browseview"
        minSdk = 28
        targetSdk = 35
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
        // x86 yalnızca emülatör denetimi için; yayınlanan APK'yı büyütmesin
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") + if (System.getenv("BV_BUILD") != null) listOf("x86", "x86_64") else emptyList() }
    }

    signingConfigs {
        create("browseview") {
            storeFile = rootProject.file("keystore/browseview.jks")
            storePassword = "browseview123"
            keyAlias = "browseview"
            keyPassword = "browseview123"
        }
    }

    buildTypes {
        release {
            // R8 ile optimize: Compose arayüzü ve genel çalışma belirgin şekilde hızlanır
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("browseview")
        }
        debug {
            signingConfig = signingConfigs.getByName("browseview")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            // Sıkıştırılmış paketle: VPN kitaplığı indirme boyutunu daha az artırır
            useLegacyPackaging = true
            // Yalnızca root'lu cihazların kullandığı parçalar
            excludes += setOf("**/libwg.so", "**/libwg-quick.so")
        }
        resources {
            excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*", "META-INF/NOTICE*")
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
    }
}

android.testOptions {
    unitTests.isReturnDefaultValues = true
    unitTests.all {
        it.testLogging {
            events("passed", "failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.datastore:datastore-preferences:1.1.7")

    val media3 = "1.9.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-datasource:$media3")

    // Dahili VPN (WireGuard, Apache 2.0)
    implementation("com.wireguard.android:tunnel:1.0.20260102")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
