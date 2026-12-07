plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 用当前分支提交数自动生成递增 versionCode；无法读取 Git 历史时中断构建
val gitCommitCount: Int = providers.exec {
    commandLine("git", "rev-list", "--count", "HEAD")
}.standardOutput.asText.map { output ->
    output.trim().toIntOrNull()
        ?: throw GradleException("无法从 git rev-list --count HEAD 解析有效的 versionCode: '$output'")
}.get()

android {
    namespace = "dev.hk256.unlockmifitness"
    // libxposed:service:102.0.0 与 miuix 0.9.5-rc04 传递依赖的 Compose 1.13.0 要求 compileSdk 至少 37.2
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "dev.hk256.unlockmifitness"
        minSdk = 28
        targetSdk = 35
        versionCode = gitCommitCount
        versionName = "1.0.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 暂用 debug 签名保证 Release 产物可直接安装验证 R8 混淆后的 Hook 行为
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        // miuix-nav 0.9.5-rc04 的内联导航 API 基于 JVM 21 字节码编译
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        // 允许在 JDK 17 Gradle 守护进程下执行 Release 打包而不被 Lint JVM 版本检查阻断
        checkReleaseBuilds = false
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    sourceSets {
        getByName("main") {
            // 挂载构建期自动生成的开源许可 JSON 资产目录
            assets.directories.add(
                layout.buildDirectory.dir("generated/openSourceLicenses/assets").get().asFile.path
            )
        }
    }
}

dependencies {
    // API 由宿主 Xposed 框架在运行时提供，绝不能打包进模块 APK
    compileOnly("io.github.libxposed:api:102.0.0")
    // Service 库用于模块配置界面与框架管理端建立跨进程 RemotePreferences 通信
    implementation("io.github.libxposed:service:102.0.0")

    val miuixVersion = "0.9.5-rc04"
    // miuix 0.9.5-rc04 的 OverlayBottomSheet / OverlayDialog 依赖 NavigationEventDispatcher，需 activity-compose 1.12+
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigationevent:navigationevent-compose:1.2.0")
    implementation("top.yukonga.miuix.kmp:miuix-ui:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-preference:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-nav:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-blur:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol:$miuixVersion")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
}

apply(from = rootProject.file("gradle/open-source-licenses.gradle.kts"))
