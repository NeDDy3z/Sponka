import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

// ONNX Runtime's Java API without the 55 MB of natives in its jar: desktop downloads those when a maths model is picked.
val onnxJava by configurations.creating { isTransitive = false }
dependencies { onnxJava(libs.onnxruntime.jvm) }
val onnxClasses by tasks.registering(Jar::class) {
    archiveFileName.set("onnxruntime-api.jar")
    destinationDirectory.set(layout.buildDirectory.dir("onnx"))
    from({ onnxJava.map { zipTree(it) } }) { exclude("ai/onnxruntime/native/**") }
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }
    }
    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }
    }
    compilerOptions {
        // LatexInternals suppresses INVISIBLE_REFERENCE on purpose; this only silences the warning about that.
        freeCompilerArgs.add("-Xdont-warn-on-error-suppression")
    }

    sourceSets {
        commonMain.dependencies {
            // api: the flavor code in :androidApp reads strings too.
            api(libs.compose.components.resources)
        }
        // Code both JVM platforms share: it may use the JDK, org.json and the other JVM libraries.
        val jvmShared by creating {
            dependsOn(commonMain.get())
            dependencies {
                // Android ships org.json in the platform, so only desktop packages the jar.
                compileOnly(libs.json)
                // Android ships the XmlPull API (kxml2) in the platform too.
                compileOnly(libs.kxml2)
                // The same API as onnxruntime-android; each platform brings its own runtime.
                compileOnly(libs.onnxruntime.jvm)
                implementation(libs.bundles.commonmark)
                implementation(libs.commonmark.autolink)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.okhttp)
                implementation(project(":materialcolor"))
            implementation(libs.androidx.lifecycle.runtime.compose)
                // On Android these resolve to the androidx artifacts the BOM pins.
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.ui)
                implementation(compose.material3)
                implementation(compose.materialIconsExtended)
                implementation(libs.latex.base)
                implementation(libs.latex.parser)
                implementation(libs.latex.renderer)
                // Without these the renderer quietly falls back to system fonts.
                implementation(libs.latex.fonts.katex)
            }
        }
        androidMain.get().dependsOn(jvmShared)
        val desktopMain by getting {
            dependsOn(jvmShared)
            dependencies {
                implementation(project(":pdfbox-desktop"))
                implementation(libs.json)
                implementation(libs.kxml2)
                implementation(libs.bcprov)
                implementation(compose.desktop.common)
                implementation(libs.lwjgl)
                implementation(libs.lwjgl.glfw)
                implementation(libs.lwjgl.opengl)
                implementation(libs.lwjgl.tinyfd)
                implementation(libs.compose.native.tray)
                implementation(libs.jcefmaven)
                runtimeOnly(files(onnxClasses))
                // shortcut: natives for every supported OS ship in every package; split per platform if size matters.
                for (os in listOf("linux", "linux-arm64", "windows", "windows-arm64")) {
                    for (m in listOf("lwjgl", "lwjgl-glfw", "lwjgl-opengl", "lwjgl-tinyfd")) runtimeOnly("org.lwjgl:$m:${libs.versions.lwjgl.get()}:natives-$os")
                }
            }
        }

        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.lifecycle.runtime.ktx)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.activity.compose)
            implementation(project.dependencies.platform(libs.androidx.compose.bom))
            implementation(libs.androidx.ui)
            implementation(libs.androidx.ui.graphics)
            implementation(libs.androidx.ui.tooling.preview)
            implementation(libs.androidx.material3)
            implementation(libs.androidx.material.icons.extended)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.pdfbox.android)
            implementation(libs.androidsvg)
            implementation(libs.argon2kt)
            implementation(libs.androidx.work.runtime)
            compileOnly(libs.onnxruntime.android)
        }
        val desktopTest by getting {
            dependencies {
                implementation(libs.junit)
                // CMP reads the system theme through Skiko's native library.
                implementation(compose.desktop.currentOs)
                implementation(compose.desktop.uiTestJUnit4)
            }
        }
        val androidUnitTest by getting {
            dependencies {
                implementation(libs.junit)
                implementation(libs.json)
                implementation(libs.kxml2)
            }
        }
    }
}

// Desktop JNI libraries, built for the host from the same sources as the APK's. Needs CMake and
// Clang (clang-cl on Windows): pick them with CC, CXX and CMAKE_GENERATOR.
val nativeSources = rootProject.file("native")
val nativeBuildDir = layout.buildDirectory.dir("natives-cmake")
val hostNatives = run {
    val os = System.getProperty("os.name").lowercase().let {
        when {
            it.startsWith("windows") -> "windows"
            it.startsWith("mac") -> "macos"
            else -> "linux"
        }
    }
    val arch = when (val a = System.getProperty("os.arch").lowercase()) {
        "amd64", "x86_64" -> "x64"
        "aarch64", "arm64" -> "arm64"
        else -> a
    }
    // Same names as DesktopPlatform.
    "natives/$os-$arch"
}
val configureNatives by tasks.registering(Exec::class) {
    environment("JAVA_HOME", System.getProperty("java.home"))
    commandLine("cmake", "-S", nativeSources, "-B", nativeBuildDir.get().asFile, "-DCMAKE_BUILD_TYPE=Release")
}
// CMake keeps its own build incremental, so these two always run.
val buildNatives by tasks.registering(Exec::class) {
    dependsOn(configureNatives)
    // A bare --parallel is an unlimited "make -j" on Linux: every PDFium file at once runs CI runners out of memory.
    commandLine("cmake", "--build", nativeBuildDir.get().asFile, "--parallel", Runtime.getRuntime().availableProcessors(), "--config", "Release", "--target", "nnotests", "nnotespdf")
}
val desktopNatives by tasks.registering(Sync::class) {
    dependsOn(buildNatives)
    // Multi-config generators (Visual Studio) put them in Release/.
    from(nativeBuildDir) {
        include("*.so", "*.dll", "*.dylib", "Release/*.dll")
        eachFile { path = name }
    }
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("natives-res/$hostNatives"))
}
// Only the test and app runtime classpaths carry them, so compiling needs no C toolchain.
kotlin.sourceSets.getByName("desktopTest").resources.srcDir(
    files(layout.buildDirectory.dir("natives-res")).builtBy(desktopNatives)
)
// Desktop tests keep their notes and caches in the build folder, never the user's.
tasks.named<Test>("desktopTest") {
    environment("XDG_DATA_HOME", layout.buildDirectory.dir("test-xdg/data").get().asFile.path)
    environment("XDG_CACHE_HOME", layout.buildDirectory.dir("test-xdg/cache").get().asFile.path)
}

compose.resources {
    // The flavor code in :androidApp reads strings too.
    publicResClass = true
    packageOfResClass = "com.neddy.nnotes.res"
    generateResClass = always
}

android {
    namespace = "com.neddy.nnotes"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }

    sourceSets.getByName("main") {
        // AGP does not package the Java resources of the shared JVM source set on its own.
        resources.srcDirs("src/jvmShared/resources")
    }
}

dependencies {
    "debugImplementation"(libs.androidx.ui.tooling)
}

// The one Java class (OffscreenBrowser) targets the same JVM as the Kotlin beside it.
tasks.named<JavaCompile>("compileDesktopMainJava") { options.release.set(21) }
