// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    repositories {
        google()
    }
    dependencies {
        /* Overrides the D8/R8 that AGP 8.10.1 bundles (8.10.9). Gradle's conflict resolution picks
         * the higher version, so this is the whole mechanism. */
        classpath("com.android.tools:r8:9.5.26")
    }
}
/* The version of the phone app and of the watch app that ships inside it, in one place. */
extra["lilybloomVersionCode"] = 65
extra["lilybloomVersionName"] = "2.0.1"

/* Bump this by hand before cutting each sideloaded test build ("beta2", "beta3", ...) and blank it
 * out before cutting the real release. */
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
