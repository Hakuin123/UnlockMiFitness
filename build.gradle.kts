buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        // 覆盖 AGP 9 内置的默认 Kotlin 编译器版本，以兼容基于 Kotlin 2.5.0 编译的 miuix 0.9.5-rc04
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

plugins {
    // AGP 9.x 已默认内置 Kotlin 支持，无需额外声明 org.jetbrains.kotlin.android
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
