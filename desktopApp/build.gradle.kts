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

compose.desktop {
    application {
        mainClass = "com.neddy.nnotes.desktop.MainKt"
    }
}
