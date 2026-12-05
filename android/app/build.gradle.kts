import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    // parcelize 已随 Kotlin 插件链在 classpath 上：只能不带 version apply，
    // 声明版本会报 "already on the classpath with an unknown version"
    id("org.jetbrains.kotlin.plugin.parcelize")
}

android {
    namespace = "com.example.hyperreader"
    // MiuiX 0.9.5-rc04 的 AAR 要求 compileSdk 37 且 minCompileMinorSdk=2，
    // 即 android-37.2（不是 37.0）；targetSdk 保持 36，不引入运行时行为变更。
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.example.hyperreader"
        minSdk = 26
        targetSdk = 36
    versionCode = 30
    versionName = "0.19.0-alpha05"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Rust EPUB 快路径（libepub_core.so）只随主流手机 ABI 打包；
        // x86_64 模拟器/ChromeOS 退回 Kotlin legacy 解析（能力不降级，仅少一层加速）。
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // 只保留中文资源：依赖库自带的几十种语言字符串不进 APK。
    androidResources {
        localeFilters += listOf("zh")
    }

    // 依赖元数据块只服务于 Play Console，侧载 APK 不需要。
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // CI 日志默认只打印异常类型，断言信息全丢，远程无法定位。
    // 打开后 --log-failed 能直接给出 expected/actual。
    testOptions {
        unitTests.all {
            it.testLogging.showExceptions = true
            it.testLogging.showStackTraces = true
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/*.version",
            "/META-INF/*.kotlin_module",
            "DebugProbesKt.bin",
            "kotlin-tooling-metadata.json",
        )
    }

    // 签名配置全部来自环境变量（CI 由 GitHub Secrets 注入），
    // 密钥与口令绝不进入版本库（AGENTS.md §10）。
    signingConfigs {
        create("release") {
            val store = System.getenv("HYPERREADER_KEYSTORE")
            val storePassword = System.getenv("HYPERREADER_STORE_PASSWORD")
            val keyAlias = System.getenv("HYPERREADER_KEY_ALIAS")
            val keyPassword = System.getenv("HYPERREADER_KEY_PASSWORD")
            if (!store.isNullOrBlank() && !storePassword.isNullOrBlank() && !keyAlias.isNullOrBlank() && !keyPassword.isNullOrBlank()) {
                storeFile = file(store)
                this.storePassword = storePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // AGP 9.x 只接受 proguard-android-optimize.txt / proguard-android.txt，
            // 旧的 proguard-optimize.txt 会在配置期直接报错。
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 缺 Secrets 时不静默降级成 debug 签名，避免产出「看起来正常」的假包
            signingConfig = signingConfigs.getByName("release")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.core)
    implementation(libs.miuix.icons.symbol)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.material)
    // material / material3 / material-icons 已于 0.9.3 全量移除：界面全部走 MiuiX
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.appcompat)
    // 不再依赖 com.google.android.material：XML 主题改用 AppCompat 父主题，
    // 省下 Material Components 的整套资源/组件（界面本来就是 MiuiX）。
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    // xy-reader 阅读器引入（0.13.0）：压缩包页面源（CBZ/CB7/CBT + CBR）
    implementation(libs.commons.compress)
    implementation(libs.junrar)
    // LNR 书源体系引入（0.14.0）：Result 类型 + 书源 XML 构建
    implementation(libs.kotlin.result)
    implementation(libs.dom4j)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso)
}
