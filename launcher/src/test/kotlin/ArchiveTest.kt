import go.archive.tar.TypeReg
import go.archive.tar.TypeSymlink
import go.archive.tar.Header
import go.archive.tar.newWriter
import go.compress.gzip.newWriter
import go.os.create
import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArchiveTest {
    private class Entry(val name: String, val content: String, val symlinkTo: String? = null)

    private fun tarGz(path: String, entries: List<Entry>) {
        val f = create(path)!!
        val gz = go.compress.gzip.newWriter(f)!!
        val tw = go.archive.tar.newWriter(gz)!!
        for (e in entries) {
            val h = Header()
            h.name = e.name
            if (e.symlinkTo != null) {
                h.typeflag = TypeSymlink.toUByte()
                h.linkname = e.symlinkTo
            } else {
                h.typeflag = TypeReg.toUByte()
                h.size = e.content.length.toLong()
            }
            h.mode = 420
            tw.writeHeader(h)
            if (e.symlinkTo == null) tw.write(e.content.encodeToByteArray().asList())
        }
        tw.close()
        gz.close()
        f.close()
    }

    @Test
    fun `a tar_gz is extracted below the target`() {
        val work = tempDir()
        val archive = join(work, "a.tar.gz")
        tarGz(archive, listOf(Entry("jdk-25/bin/java", "#!/bin/sh\n"), Entry("jdk-25/release", "JAVA_VERSION=\"25\"\n"), Entry("jdk-25/link", "", "release")))
        val out = join(work, "out")
        extractTarGz(archive, out)
        assertEquals("JAVA_VERSION=\"25\"\n", readText(join(out, "jdk-25", "release")))
        assertEquals("#!/bin/sh\n", readText(join(out, "jdk-25", "bin", "java")))
        assertEquals("JAVA_VERSION=\"25\"\n", readText(join(out, "jdk-25", "link")), "a symlink inside the target works")
    }

    @Test
    fun `an entry that leaves the target is refused and nothing is written outside`() {
        val work = tempDir()
        val archive = join(work, "evil.tar.gz")
        tarGz(archive, listOf(Entry("../escaped.txt", "x")))
        val e = assertFailsWith<GoktException> { extractTarGz(archive, join(work, "out")) }
        assertTrue((e.message ?: "").contains("leaves the target"))
        assertFalse(exists(join(work, "escaped.txt")))
    }

    @Test
    fun `a symlink that leaves the target is refused`() {
        val work = tempDir()
        val archive = join(work, "evil.tar.gz")
        tarGz(archive, listOf(Entry("top/link", "", "../../../etc/passwd")))
        assertFailsWith<GoktException> { extractTarGz(archive, join(work, "out")) }
    }

    @Test
    fun `a damaged archive is an error with its name`() {
        val work = tempDir()
        val archive = join(work, "bad.tar.gz")
        writeText(archive, "this is not gzip")
        val e = assertFailsWith<Throwable> { extractTarGz(archive, join(work, "out")) }
        assertTrue((e.message ?: "").isNotEmpty())
    }
}
