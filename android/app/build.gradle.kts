plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.medreminder.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.medreminder.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 18
        versionName = "2.6.1"
    }

    /**
     * 固定 debug 签名。
     *
     * 仓库自带 keystore/debug.jks（口令 android，仅供调试），本地与 CI 都用它签名，
     * 这样每一轮 CI 打出来的包都能覆盖上一轮安装的包 —— GitHub runner 每次都是全新环境，
     * 若用默认的 ~/.android/debug.keystore，每轮签名都不同，升级安装会直接报签名冲突。
     *
     * 上架/正式分发请另外配 release keystore 与 secrets，不要用这份。
     */
    signingConfigs {
        create("sharedDebug") {
            val ks = rootProject.file("keystore/debug.jks")
            if (ks.exists()) {
                storeFile = ks
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        debug {
            if (rootProject.file("keystore/debug.jks").exists()) {
                signingConfig = signingConfigs.getByName("sharedDebug")
            }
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.testLogging {
                events("passed", "failed", "skipped")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
}
