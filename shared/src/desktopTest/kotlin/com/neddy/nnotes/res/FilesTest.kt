package com.neddy.nnotes.res

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bundled files are on the desktop classpath under the same paths Android reads. */
class FilesTest {
    @Test fun bundledFilesAreReadable() = runBlocking {
        for (path in listOf("files/scm/kotlin.scm", "files/templates/AI.md", "files/math/pix2text-mfr.json")) {
            assertTrue(path, Res.readBytes(path).isNotEmpty())
        }
    }
}
