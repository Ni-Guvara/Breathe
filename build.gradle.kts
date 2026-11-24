plugins {
    // Android Studio 的 AGP 兼容检查上限是 8.5.0，所以这里锁 8.5.0。
    // AGP 8.5 要求 Gradle 8.7 —— 正好是本地离线包里的版本。
    id("com.android.application") version "8.5.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
}
