buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        // AGP 9 builds Kotlin itself (no separate Kotlin plugin). This sets the Kotlin version it
        // uses: 2.4.21, newer than the 2.2.10 that AGP 9 brings.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.5.2" apply false
}
