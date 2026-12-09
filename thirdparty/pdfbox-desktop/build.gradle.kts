// Apache PDFBox moved to pdfbox-android's packages, so the shared PDF code compiles against either.
plugins {
    `java-library`
    alias(libs.plugins.shadow)
}

val bundled by configurations.creating

dependencies {
    bundled(libs.pdfbox)
}

tasks.shadowJar {
    archiveClassifier.set("")
    configurations = listOf(bundled)
    relocate("org.apache.pdfbox", "com.tom_roush.pdfbox")
    relocate("org.apache.fontbox", "com.tom_roush.fontbox")
}

configurations {
    // Consumers get only the relocated jar.
    listOf(apiElements, runtimeElements).forEach {
        it.configure {
            outgoing.artifacts.clear()
            outgoing.variants.clear()
            outgoing.artifact(tasks.shadowJar)
        }
    }
}
