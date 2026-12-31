plugins {
    // v7.0: toolchain exigido pelo alphaTab (Kotlin 2.1 / AGP 8.9). A 8.9.1 é a primeira que aceita compileSdk 36
    id("com.android.application") version "8.9.1" apply false
    id("org.jetbrains.kotlin.android") version "2.1.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21" apply false
}
