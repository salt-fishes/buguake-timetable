plugins {
    // AGP 8.9.x 是首个官方支持 compileSdk 36 的分支（配合 Gradle 8.11.1）
    id("com.android.application") version "9.3.1" apply false
    id("com.android.library") version "9.3.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
    id("com.google.devtools.ksp") version "2.2.10-2.0.2" apply false
}
