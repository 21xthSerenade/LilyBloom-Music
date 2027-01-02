import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

group = "com.lilybloom.music"
version = "3.0.0-linux.1"

kotlin { jvmToolchain(17) }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material3:material3:1.13.0")
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation(project(":shared"))
    implementation(project(":sharedUi"))
}

compose.desktop {
    application {
        mainClass = "com.lilybloom.music.linux.MainKt"
        jvmArgs += listOf("-Xms32m", "-Xmx512m", "-XX:+UseG1GC")
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.AppImage)
            packageName = "LilyBloom Music"
            packageVersion = "3.0.0"
            vendor = "21xthSerenade"
            description = "Your sound in bloom"
            linux { menuGroup = "AudioVideo"; shortcut = true }
        }
    }
}
