import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
}

// The JNI libraries :shared builds for the host (natives/<os>-<arch>/).
sourceSets.main {
    resources.srcDir(files(project(":shared").layout.buildDirectory.dir("natives-res")).builtBy(":shared:desktopNatives"))
}

// "0.9.13-1.19.6" is xnotes' version then Sponka's, "1.19.12-desktop" a labeled pre-release; installers take the last three numbers.
val appVersion = Regex("versionName = \"([^\"]+)\"").find(rootProject.file("androidApp/build.gradle.kts").readText())!!.groupValues[1]
val installerVersion = Regex("""\d+\.\d+\.\d+""").findAll(appVersion).last().value

compose.desktop {
    application {
        mainClass = "com.neddy.nnotes.desktop.MainKt"
        jvmArgs += listOf("-Dsponka.version=$appVersion", "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED",
            // Chromium (jcefmaven) reaches into AWT peers.
            "--add-opens=java.desktop/sun.awt=ALL-UNNAMED", "--add-opens=java.desktop/java.awt.peer=ALL-UNNAMED")
        // A Google "Desktop app" OAuth client; its secret is not secret, Google says, since every install carries it.
        for ((key, env) in listOf("clientId" to "GDRIVE_DESKTOP_CLIENT_ID", "clientSecret" to "GDRIVE_DESKTOP_CLIENT_SECRET")) {
            val value = (findProperty("gdrive.desktop.$key") as String?) ?: System.getenv(env)
            if (!value.isNullOrBlank()) jvmArgs += "-Dsponka.gdrive.$key=$value"
        }

        nativeDistributions {
            // shortcut: macOS later: add TargetFormat.Dmg and a macOS { iconFile = sponka.icns } block.
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.Exe)
            packageName = "Sponka"
            packageVersion = installerVersion
            description = "Notebook, infinite canvas, e-reader and sketchbook"
            vendor = "Sponka"
            licenseFile.set(rootProject.file("LICENSE"))
            modules("java.instrument", "java.management", "java.naming", "java.net.http", "java.prefs", "java.sql", "jdk.accessibility", "jdk.charsets", "jdk.crypto.ec", "jdk.management", "jdk.unsupported")

            val icons = project.file("icons")
            fileAssociation("application/x-sponka-note", "xnote", "Sponka note", icons.resolve("sponka-256.png"), icons.resolve("sponka.ico"))
            fileAssociation("application/x-sponka-canvas", "xcanvas", "Sponka canvas", icons.resolve("sponka-256.png"), icons.resolve("sponka.ico"))
            // No Linux icon for PDFs: xdg would set it as every PDF's icon system-wide.
            fileAssociation("application/pdf", "pdf", "PDF document", null, icons.resolve("sponka.ico"))

            linux {
                packageName = "sponka"
                iconFile.set(icons.resolve("sponka-512.png"))
                appCategory = "Office"
                menuGroup = "Office"
                shortcut = true
                rpmLicenseType = "MIT"
            }
            windows {
                iconFile.set(icons.resolve("sponka.ico"))
                dirChooser = true
                perUserInstall = true
                menuGroup = "Sponka"
                shortcut = true
                // Fixed so a new installer upgrades the old install instead of adding a second one.
                upgradeUuid = "3f1f6a3e-6d0b-4c8e-9a52-6b8f0c1d2e47"
            }
        }
    }
}

// An AppImage from the distributable; needs appimagetool on PATH (or -Pappimagetool=/path/to/it).
val packageAppImageManual by tasks.registering(Exec::class) {
    group = "compose desktop"
    dependsOn("createDistributable")
    val app = layout.buildDirectory.dir("compose/binaries/main/app/Sponka")
    val appDir = layout.buildDirectory.dir("appimage/Sponka.AppDir")
    val out = layout.buildDirectory.dir("compose/binaries/main/appimage")
    val arch = when (System.getProperty("os.arch")) {
        "amd64", "x86_64" -> "x86_64"
        "aarch64", "arm64" -> "aarch64"
        else -> System.getProperty("os.arch")
    }
    val version = installerVersion
    val tool = (findProperty("appimagetool") as String?) ?: "appimagetool"
    doFirst {
        val dir = appDir.get().asFile
        dir.deleteRecursively()
        copy { from(app); into(dir.resolve("Sponka")) }
        dir.resolve("Sponka/bin/Sponka").setExecutable(true)
        dir.resolve("AppRun").apply {
            writeText("#!/bin/sh\nexec \"\$(dirname \"\$(readlink -f \"\$0\")\")/Sponka/bin/Sponka\" \"\$@\"\n")
            setExecutable(true)
        }
        dir.resolve("sponka.desktop").writeText(
            """
            [Desktop Entry]
            Type=Application
            Name=Sponka
            Comment=Notebook, infinite canvas, e-reader and sketchbook
            Exec=Sponka %F
            Icon=sponka
            Categories=Office;
            MimeType=application/x-sponka-note;application/x-sponka-canvas;application/pdf;
            StartupWMClass=sponka-Sponka
            """.trimIndent() + "\n",
        )
        project.file("icons/sponka-256.png").copyTo(dir.resolve("sponka.png"))
        out.get().asFile.mkdirs()
    }
    environment("ARCH", arch)
    commandLine(tool, appDir.get().asFile.path, out.get().file("Sponka-$version-$arch.AppImage").asFile.path)
}
