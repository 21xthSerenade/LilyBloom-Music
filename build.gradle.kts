buildscript {
    repositories {
        google()
    }
    dependencies {
        classpath("com.android.tools:r8:9.5.26")
    }
}
extra["lilybloomVersionCode"] = 65
extra["lilybloomVersionName"] = "2.0.1"

extra["lilybloomBetaSuffix"] = "beta1"

plugins {
    id("com.android.application") version "8.10.1" apply false
    id("com.android.library") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    id("org.jetbrains.kotlin.multiplatform") version "2.5.0" apply false
    id("org.jetbrains.kotlin.jvm") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
    id("org.jetbrains.compose") version "1.10.3" apply false
}
