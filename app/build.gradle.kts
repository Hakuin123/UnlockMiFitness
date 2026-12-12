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

// 集中维护基础版本名；CI 预发布构建可通过 -PversionSuffix 动态注入后缀，无需为测试包额外提交代码
val baseVersionName = "1.0.1"
val versionSuffix = providers.gradleProperty("versionSuffix").orNull
    ?.trim()
    ?.removePrefix("-")
    ?.takeIf { it.isNotEmpty() }
val defaultPrereleaseSuffix = providers.gradleProperty("defaultPrereleaseSuffix").orNull
    ?.trim()
    ?.removePrefix("-")
    ?.takeIf { it.isNotEmpty() }
val appVersionName = when {
    versionSuffix != null -> if (baseVersionName.contains('-')) "$baseVersionName.$versionSuffix" else "$baseVersionName-$versionSuffix"
    // 仅当基础版本名未自带预发布标识时才补齐默认短哈希后缀，避免对已声明的 1.0.2-beta.1 重复追加
    defaultPrereleaseSuffix != null && !baseVersionName.contains('-') -> "$baseVersionName-$defaultPrereleaseSuffix"
    else -> baseVersionName
}

// 从环境变量读取正式签名信息（使用 Provider 以兼容 Gradle Configuration Cache）
val rawStoreFile = providers.environmentVariable("SIGNING_STORE_FILE").orNull
val rawStorePassword = providers.environmentVariable("SIGNING_STORE_PASSWORD").orNull
val rawKeyAlias = providers.environmentVariable("SIGNING_KEY_ALIAS").orNull
val rawKeyPassword = providers.environmentVariable("SIGNING_KEY_PASSWORD").orNull
val requireReleaseSigning = providers.gradleProperty("requireReleaseSigning").orNull.toBoolean()
val hasAnySigningEnv = listOf(rawStoreFile, rawStorePassword, rawKeyAlias, rawKeyPassword).any { it != null }

val releaseStoreFile = rawStoreFile?.trim()?.takeIf { it.isNotEmpty() }?.let { path ->
    // 兼容从仓库根目录或 :app 模块目录传入相对路径
    file(path).takeIf { it.isFile } ?: rootProject.file(path)
}
val releaseStorePassword = rawStorePassword?.takeIf { it.isNotBlank() }
val releaseKeyAlias = rawKeyAlias?.trim()?.takeIf { it.isNotEmpty() }
val releaseKeyPassword = rawKeyPassword?.takeIf { it.isNotBlank() }

// 显式要求正式签名或传入任一签名变量时，若缺项或证书路径无效则立即报错，避免静默退回 debug 签名
if (requireReleaseSigning || hasAnySigningEnv) {
    val store = releaseStoreFile
    if (store == null ||
        releaseStorePassword == null ||
        releaseKeyAlias == null ||
        releaseKeyPassword == null
    ) {
        throw GradleException(
            "正式签名配置不完整：请确保 SIGNING_STORE_FILE、SIGNING_STORE_PASSWORD、SIGNING_KEY_ALIAS、SIGNING_KEY_PASSWORD 均已配置且非空"
        )
    }
    if (!store.isFile) {
        throw GradleException("未找到 SIGNING_STORE_FILE 指定的签名证书文件: ${store.absolutePath}")
    }
}
val hasReleaseSigning = releaseStoreFile != null &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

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
        versionName = appVersionName
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 优先使用环境变量注入的正式签名；未配置时回退 debug 签名以便本地直接安装验证 R8 混淆产物
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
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

// 供 CI 工作流直接读取构建期计算出的版本号，避免通过正则硬解析 Gradle 脚本
tasks.register("printVersionInfo") {
    val code = gitCommitCount
    val name = appVersionName
    doLast {
        println("VERSION_CODE=$code")
        println("VERSION_NAME=$name")
    }
}
