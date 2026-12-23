import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

group = "com.lilybloom.music"
version = "0.1.0-beta.1"

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material3:material3:1.7.3")
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation(project(":shared"))
    implementation("net.java.dev.jna:jna-platform:5.17.0")
    testImplementation(kotlin("test"))
}

val rustCoreDir = layout.projectDirectory.dir("rust-core")
val rustTargetDir = rustCoreDir.dir("target/release")
val nativeResourceDir = layout.buildDirectory.dir("generated/nativeResources")

val cargoExecutable: String? =
    System.getenv("CARGO")
        ?: listOf(
            File(System.getProperty("user.home"), ".cargo/bin/cargo"),
            File(System.getProperty("user.home"), ".cargo/bin/cargo.exe"),
        ).firstOrNull { it.isFile }?.absolutePath
        ?: runCatching {
            val process = ProcessBuilder("cargo", "--version").redirectErrorStream(true).start()
            if (process.waitFor() == 0) "cargo" else null
        }.getOrNull()

val buildRustCore by tasks.registering(Exec::class) {
    group = "build"
    description = "Builds the shared Rust core for the desktop host."
    onlyIf { cargoExecutable != null }
    workingDir = rustCoreDir.asFile
    commandLine(cargoExecutable ?: "cargo", "build", "--release")
    inputs.dir(rustCoreDir.dir("src"))
    inputs.file(rustCoreDir.file("Cargo.toml"))
    outputs.dir(rustTargetDir)
}

val copyRustCore by tasks.registering(Copy::class) {
    dependsOn(buildRustCore)
    onlyIf { cargoExecutable != null }
    from(rustTargetDir) {
        include("lilybloom_core.dll", "liblilybloom_core.so", "liblilybloom_core.dylib")
    }
    into(nativeResourceDir.map { it.dir("native") })
}

sourceSets {
    main {
        resources.srcDir(nativeResourceDir)
    }
}

tasks.processResources {
    dependsOn(copyRustCore)
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "com.lilybloom.music.windows.MainKt"
        jvmArgs += listOf("-Xms32m", "-Xmx512m", "-XX:+UseG1GC")

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "LilyBloom Music"
            packageVersion = "0.1.0"
            vendor = "21xthSerenade"
            description = "Your sound in bloom"

            windows {
                menu = true
                shortcut = true
                perUserInstall = true
                upgradeUuid = "8f2d7c1e-4b6a-4f9d-9c3a-21a7b6c5d401"
            }
        }
    }
}
