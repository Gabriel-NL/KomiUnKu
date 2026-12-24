package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TransferTest {
    @get:Rule val temp = TemporaryFolder()

    private fun extract(vararg paths: String): File {
        val archive = temp.newFile()
        ZipOutputStream(archive.outputStream()).use { out ->
            for (path in paths) {
                out.putNextEntry(ZipEntry(path))
                out.write("test".toByteArray())
                out.closeEntry()
            }
        }
        val target = File(temp.newFolder(), "extracted")
        unpack(archive, target)
        return target
    }

    @Test fun validPackage() {
        val dir = extract("Series/Chapter 1.cbz", "Series/ComicInfo.xml", "Series/ExportManifest.xml")
        assertEquals("test", File(dir, "Chapter 1.cbz").readText())
    }

    @Test fun rejectTraversalAndCollisions() {
        for (path in listOf("../file.cbz", "a/../file.cbz", "a/D:bad.cbz", "/a/b.cbz", "a/run.exe")) {
            assertThrows(IllegalArgumentException::class.java) { extract(path) }
        }
        assertThrows(IllegalArgumentException::class.java) { extract("a/1.cbz", "a/1.CBZ") }
        assertThrows(IllegalArgumentException::class.java) { extract("a/1.cbz", "b/2.cbz") }
    }

    private fun data(vararg ids: Int): PackageData {
        val dir = temp.newFolder()
        val nodes = ids.joinToString("") {
            File(dir, "$it.cbz").writeText("fixture")
            """<Chapter ID="$it" Number="$it" File="$it.cbz"/>"""
        }
        File(dir, "ComicInfo.xml").writeText(
            "<ComicInfo><Title>A</Title><Chapters>$nodes</Chapters></ComicInfo>")
        return packageData(dir)
    }

    @Test fun missingReferenceRejected() {
        val dir = data(1, 2).dir
        File(dir, "2.cbz").delete()
        assertThrows(IllegalArgumentException::class.java) { packageData(dir) }
    }

    @Test fun enforceStreamBudget() {
        assertThrows(IllegalArgumentException::class.java) {
            "12345".byteInputStream().boundedCopy(java.io.ByteArrayOutputStream(), 4)
        }
    }
}
