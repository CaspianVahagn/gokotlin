package gokotlin.tests.compare

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-797: the parts of `compareJvm` that need no compiler; the runs themselves are the task (docs/release.md). */
class CompareJvmTest {
    @Test
    fun `the same seed gives the same programs, another one others`() {
        val texts = (0 until 40).map { Generator(7, it).program().text }
        assertEquals(texts, (0 until 40).map { Generator(7, it).program().text })
        assertEquals(40, texts.toSet().size)
        assertNotEquals(texts[3], Generator(8, 3).program().text)
        // a program does not depend on how many are made
        assertEquals(texts[39], Generator(7, 39).program().text)
    }

    @Test
    fun `the parts of a program are balanced and an Int stays small`() {
        for (i in 0 until 40) {
            val p = Generator(1, i).program()
            for ((open, close) in listOf('{' to '}', '(' to ')')) assertEquals(p.text.count { it == open }, p.text.count { it == close }, p.name)
            assertTrue(p.tree.walk().filter { it.type == Type.INT }.all { it.bound < 1L shl 32 }, p.name)
        }
    }

    @Test
    fun `a rule is read with its scopes and variables`() {
        val r = Rule.parse("effect 3 List<A> = `List<B>`.map { @B -> `!A` }")
        assertEquals(setOf("effect"), r.flags)
        assertEquals(3, r.weight)
        assertEquals("List<A>", r.type.toString())
        assertTrue(r.atom)
        val holes = r.tokens.filterIsInstance<Token.Hole>()
        assertEquals(listOf("", "!"), holes.map { it.kind })
        assertEquals(listOf(false, true), holes.map { it.enclosed })
        assertFalse(Rule.parse("Int = `Int` / `Int`").atom)
        assertFalse(Rule.parse("Range = `Tiny`..`Tiny`").atom)
    }

    @Test
    fun `smaller programs leave out statements and keep the type of a part`() {
        val g = Generator(1, 2)
        val p = g.program()
        val smaller = p.tree.smaller(g::literals).take(300).map { it.of(p.tree) }.toList()
        assertTrue(smaller.isNotEmpty())
        assertTrue(smaller.all { it.size <= p.tree.size && it.type == p.tree.type })
    }

    @Test
    fun `a reduction ends a few rounds after the last smaller program`(@TempDir dir: Path) {
        // the part in parentheses, replaced by what it holds, gets its parentheses again: a step that changes nothing
        val sum = Node(Type.INT, listOf("1 + 2"), 3, atom = false)
        val statement = Node(Type.STMT, listOf("println(", Node(Type.INT, listOf("(", sum, ")"), 3), ")"))
        val rest = Node(Type.STMT, listOf("println(3)"))
        val program = Program("s1p0001", Type.block(listOf(rest, statement)))
        var rounds = 0
        val compare = { programs: List<Program>, _: List<Boolean> ->
            rounds++
            programs.associate { it.name to listOf(Outcome(if ("1 + 2" in it.tree.render()) Kind.DIFFERENT else Kind.SAME, false, "")) }
        }
        val finding = Finding(program.name, Outcome(Kind.DIFFERENT, false, ""))
        Reducer(compare, mapOf(program.name to Generator(1, 1))).reduce(listOf(finding), mapOf(program.name to program), dir)
        assertTrue(Files.readString(dir.resolve("s1p0001-dev.kt")).endsWith("\n\nprintln((1 + 2))\n"))
        // one round that finds it, at most three without a smaller program, and the run that writes the result
        assertTrue(rounds <= 5, "$rounds runs")
    }

    @Test
    fun `a known difference covers only itself`(@TempDir dir: Path) {
        val f = Finding("s1p0001", Outcome(Kind.DIFFERENT, false, "", jvm = "a\nb\n", go = "a\nc\n"))
        val same = Finding("s1p0001", Outcome(Kind.DIFFERENT, false, "", jvm = "a\nb\n", go = "a\nc\n"))
        val more = Finding("s1p0001", Outcome(Kind.DIFFERENT, false, "", jvm = "a\nb\n", go = "x\nc\n"))
        val file = dir.resolve("known.txt")
        Files.writeString(file, "# comment\ns1p0001 dev DIFFERENT ${f.signature} late-read\n")
        val known = Known.read(file).single()
        assertTrue(known.covers(same))
        assertFalse(known.covers(more))
        assertFalse(known.covers(Finding("s1p0002", f.outcome)))
        assertTrue(Known("s1p0001", "dev", "DIFFERENT", "*", "random").covers(more))
    }

    @Test
    fun `the signature of a message does not depend on its position`() {
        fun of(text: String) = Finding("s1p0001", Outcome(Kind.INVALID_GO, false, text)).signature
        assertEquals(of("../go-src-dev/s1p0001.kt:12:3: declared and not used: x"), of("../go-src-dev/s1p0001.kt:7:30: declared and not used: x"))
        assertNotEquals(of("../go-src-dev/s1p0001.kt:12:3: declared and not used: x"), of("../go-src-dev/s1p0001.kt:12:3: declared and not used: y"))
    }
}
