package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-206 (Q552): the source facts of the project layout are parsed once per content; the cache never changes a result. */
class SourceFactsCacheTest {
    /** [SourceFacts.of] that records the texts it parses. */
    private class CountingParse : (String) -> SourceFacts {
        val parsed = ArrayList<String>()
        override fun invoke(text: String): SourceFacts { parsed += text; return SourceFacts.of(text) }
    }

    private fun write(dir: Path, name: String, text: String): Path = dir.resolve(name).also { Files.createDirectories(it.parent); Files.writeString(it, text) }

    private val main = "package app\n\nimport go.strings.toUpper\n\nsuspend fun main() {\n    println(toUpper(go.os.args[0]))\n}\n"
    private val util = "package app.util\n\nfun twice(x: Int) = 2 * x\n"
    private val model = "package app.model\n\nclass User(val name: String)\n"

    @Test
    fun `a second load parses nothing, a changed file is parsed alone, and the facts are those of the parse`(@TempDir dir: Path) {
        val cache = dir.resolve("build/gokt/source-facts")
        val files = listOf(write(dir, "src/Main.kt", main), write(dir, "src/util/Util.kt", util), write(dir, "src/model/User.kt", model))
        val expected = files.associateWith { SourceFacts.of(Files.readString(it)) }

        val first = CountingParse()
        assertEquals(expected, SourceFactsCache.facts(cache, "tc", files, first))
        assertEquals(3, first.parsed.size)
        assertTrue(Files.isRegularFile(cache))
        val written = Files.readAllBytes(cache)

        val second = CountingParse()
        assertEquals(expected, SourceFactsCache.facts(cache, "tc", files, second))
        assertEquals(emptyList<String>(), second.parsed)
        assertArrayEquals(written, Files.readAllBytes(cache), "nothing parsed: the file is not rewritten")

        // one file changes: it alone is parsed, the others come from the cache
        val changed = util.replace("fun twice", "fun main() {}\nfun twice")
        Files.writeString(files[1], changed)
        val third = CountingParse()
        val facts = SourceFactsCache.facts(cache, "tc", files, third)
        assertEquals(listOf(changed), third.parsed)
        assertTrue(facts.getValue(files[1]).declaresMain)
        assertEquals(expected.filterKeys { it != files[1] }, facts.filterKeys { it != files[1] }) // not `- files[1]`: a Path is an Iterable of its names
        assertEquals(files, facts.keys.toList(), "in the order of the sources")

        // and the next load knows the new content
        val fourth = CountingParse()
        assertEquals(facts, SourceFactsCache.facts(cache, "tc", files, fourth))
        assertEquals(emptyList<String>(), fourth.parsed)
    }

    @Test
    fun `a moved file and a second file with the same content are not parsed again`(@TempDir dir: Path) {
        val cache = dir.resolve("cache/source-facts")
        val a = write(dir, "a/Util.kt", util)
        SourceFactsCache.facts(cache, "tc", listOf(a), CountingParse())
        val b = write(dir, "b/Util.kt", util)
        Files.delete(a)
        val p = CountingParse()
        assertEquals(mapOf(b to SourceFacts.of(util)), SourceFactsCache.facts(cache, "tc", listOf(b), p))
        assertEquals(emptyList<String>(), p.parsed)
        val c = write(dir, "c/Copy.kt", model)
        val d = write(dir, "d/Copy.kt", model)
        val q = CountingParse()
        SourceFactsCache.facts(cache, "tc", listOf(c, d), q)
        assertEquals(listOf(model), q.parsed)
    }

    @Test
    fun `another toolchain, a damaged or a truncated file is no cache`(@TempDir dir: Path) {
        val cache = dir.resolve("source-facts")
        val files = listOf(write(dir, "Main.kt", main), write(dir, "Util.kt", util))
        val expected = files.associateWith { SourceFacts.of(Files.readString(it)) }
        SourceFactsCache.facts(cache, "tc", files, CountingParse())
        val good = Files.readAllLines(cache)

        val other = CountingParse()
        assertEquals(expected, SourceFactsCache.facts(cache, "another toolchain", files, other))
        assertEquals(2, other.parsed.size)

        val damaged = listOf(
            good.dropLast(1), // no end line
            good.take(2) + good.last(), // an entry missing: the count does not match
            good.mapIndexed { i, l -> if (i == 1) l.replace("\t", " ") else l },
            good.mapIndexed { i, l -> if (i == 1) l.substringBeforeLast('\t') + "\tX,1,1,os" else l },
            good.mapIndexed { i, l -> if (i == 1) l.substring(0, 20) else l },
            listOf("garbage"),
            emptyList(),
        )
        for (lines in damaged) {
            SourceFactsCache.facts(cache, "tc", files, CountingParse()) // the good file for the toolchain "tc"
            Files.write(cache, lines)
            val p = CountingParse()
            assertEquals(expected, SourceFactsCache.facts(cache, "tc", files, p), lines.toString())
            assertEquals(2, p.parsed.size, lines.toString())
        }
        Files.write(cache, byteArrayOf(0xff.toByte(), 0xfe.toByte(), 0))
        assertEquals(expected, SourceFactsCache.facts(cache, "tc", files, CountingParse()))
    }

    @Test
    fun `names with spaces, separators and non-ASCII characters come back as they were, and the file does not depend on the order of the sources`(@TempDir dir: Path) {
        val text = "package `a b`.`c,d`.é\n\nimport go.`x/y`.`tab\there`\nimport go.net.http.*\n\nfun f(r: go.net.http.Request) = go.strings.toUpper(\"\")\n"
        val files = listOf(write(dir, "One.kt", text), write(dir, "Two.kt", "fun main() {}\n"), write(dir, "Empty.kt", ""))
        val expected = files.associateWith { SourceFacts.of(Files.readString(it)) }
        assertEquals("a b.c,d.é", expected.getValue(files[0]).packageName)
        assertTrue(expected.getValue(files[0]).goNames.size >= 4, expected.toString())
        val cache = dir.resolve("source-facts")
        SourceFactsCache.facts(cache, "tc", files, CountingParse())
        val p = CountingParse()
        assertEquals(expected, SourceFactsCache.facts(cache, "tc", files, p))
        assertEquals(emptyList<String>(), p.parsed)

        val reversed = dir.resolve("reversed")
        SourceFactsCache.facts(reversed, "tc", files.reversed(), CountingParse())
        assertArrayEquals(Files.readAllBytes(cache), Files.readAllBytes(reversed))
    }

    @Test
    fun `malformed UTF-8 fails as reading the file fails, an unwritable cache is no error`(@TempDir dir: Path) {
        val bad = dir.resolve("Bad.kt").also { Files.write(it, byteArrayOf('f'.code.toByte(), 0xc3.toByte(), 0x28)) }
        assertThrows(java.nio.charset.CharacterCodingException::class.java) { SourceFactsCache.facts(dir.resolve("source-facts"), "tc", listOf(bad)) }
        val f = write(dir, "Util.kt", util)
        val blocked = dir.resolve("blocked").also { Files.writeString(it, "a file, not a directory") }
        assertEquals(mapOf(f to SourceFacts.of(util)), SourceFactsCache.facts(blocked.resolve("source-facts"), "tc", listOf(f)))
        assertFalse(Files.isDirectory(blocked))
    }
}
