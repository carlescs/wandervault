package cat.company.wandervault

import cat.company.wandervault.data.repository.BACKUP_DOCUMENTS_DIR
import cat.company.wandervault.data.repository.BACKUP_IMAGES_DIR
import cat.company.wandervault.data.repository.extractBackupArchive
import cat.company.wandervault.data.repository.putDirectory
import cat.company.wandervault.data.repository.putFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupArchiveTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun archive(write: ZipOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { out -> ZipOutputStream(out).use(write) }.toByteArray()

    private fun ZipOutputStream.putText(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray())
        closeEntry()
    }

    private fun extract(bytes: ByteArray): File = temp.newFolder("stage").also { stage ->
        extractBackupArchive(bytes.inputStream(), stage, rootFiles = setOf("db"))
    }

    @Test
    fun `documents and images survive a round trip`() {
        val db = temp.newFile("db").apply { writeText("database") }
        val images = temp.newFolder("img").apply { File(this, "cover.jpg").writeText("cover") }
        val documents = temp.newFolder("docs").apply { File(this, "ticket.pdf").writeText("ticket") }

        val stage = extract(
            archive {
                putFile("db", db)
                putDirectory(BACKUP_IMAGES_DIR, images)
                putDirectory(BACKUP_DOCUMENTS_DIR, documents)
            },
        )

        assertEquals("database", File(stage, "db").readText())
        assertEquals("cover", File(stage, "images/cover.jpg").readText())
        assertEquals("ticket", File(stage, "documents/ticket.pdf").readText())
    }

    @Test
    fun `missing documents folder is staged as an empty folder`() {
        val stage = extract(archive { putDirectory(BACKUP_DOCUMENTS_DIR, File(temp.root, "absent")) })

        assertTrue(File(stage, "documents").isDirectory)
        assertEquals(0, File(stage, "documents").listFiles()?.size)
    }

    @Test
    fun `older backup without documents stages no documents folder`() {
        val stage = extract(archive { putText("db", "x"); putText("images/a.jpg", "a") })

        assertTrue(File(stage, "images/a.jpg").exists())
        assertFalse(File(stage, "documents").exists())
    }

    @Test
    fun `entries that escape the folder or are unknown are ignored`() {
        val stage = extract(
            archive {
                putText("../evil", "x")
                putText("documents/../../evil", "x")
                putText("documents/..", "x")
                putText("other/file", "x")
            },
        )

        assertFalse(File(temp.root, "evil").exists())
        assertFalse(File(stage, "other").exists())
        assertEquals(0, File(stage, "documents").listFiles()?.size)
    }
}
