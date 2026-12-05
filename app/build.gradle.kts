plugins {
    id("com.android.application") version "9.1.0" apply false
    // Miuix 0.9.5-rc04 由 Kotlin 2.5.0 编译（metadata 版本前向不兼容），消费侧必须同版
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
