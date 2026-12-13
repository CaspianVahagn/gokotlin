package gokotlin.driver

import gokotlin.backend.KeyValuePairs
import gokotlin.backend.KeyValuePairs.Arg.ATTR
import gokotlin.backend.KeyValuePairs.Arg.DYNAMIC
import gokotlin.backend.KeyValuePairs.Arg.OTHER
import gokotlin.backend.KeyValuePairs.Arg.PAIR
import gokotlin.backend.KeyValuePairs.Arg.PAIR_RUN
import gokotlin.backend.KeyValuePairs.Arg.RUN
import gokotlin.backend.KeyValuePairs.Arg.STRING
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-293: the warning for a Kotlin `Pair` at a key position of a slog key-value function (golden `slog_pair_warning` has the messages, the Go, vet and the run). */
class KeyValuePairsTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver
    private val bindings = NativeStubs(repo.resolve("build/test-bindings"))

    /** The positions (`line:col`) of the warnings of [source]; the source must compile. */
    private fun warnings(dir: Path, source: String): List<String> {
        val kt = dir.resolve("t.kt")
        Files.writeString(kt, source.trimIndent() + "\n")
        val r = Driver.compile(listOf(kt), dir.resolve("out"), dir, stubs = bindings.stubsFor("kv_pairs", listOf(kt)))
        assertTrue(r.ok, r.diagnostics.joinToString("\n") + (r.internalError ?: ""))
        assertTrue(Files.isRegularFile(dir.resolve("out/t.go")))
        return r.diagnostics.filter { "Kotlin Pair" in it }.map { it.removePrefix("t.kt:").substringBefore(": warning") }
    }

    @Test
    fun `the key positions follow slog's reading of the argument list`() {
        val cases = listOf(
            listOf(PAIR) to 0,
            listOf(STRING, PAIR) to null, // the value of a key
            listOf(STRING, OTHER, PAIR) to 2,
            listOf(ATTR, PAIR) to 1,
            listOf(OTHER, PAIR) to 1, // a !BADKEY of its own, then a key again
            listOf(DYNAMIC, PAIR) to null, // may be the value of a key
            listOf(DYNAMIC, OTHER, PAIR) to 2, // OTHER is a value or a !BADKEY: a key follows either way
            listOf(DYNAMIC, ATTR, PAIR) to 2,
            listOf(DYNAMIC, STRING, PAIR) to null,
            listOf(DYNAMIC, PAIR, PAIR) to 2,
            listOf(RUN, PAIR) to null,
            listOf(PAIR_RUN) to 0,
            listOf(STRING, PAIR_RUN) to null,
            listOf(STRING, STRING, PAIR) to 2,
            emptyList<KeyValuePairs.Arg>() to null,
        )
        for ((args, want) in cases) assertEquals(want, KeyValuePairs.pairAtKey(args), args.toString())
    }

    @Test
    fun `a Pair at a key position of a slog key-value function or method is a warning at the Pair, also in a lambda`(@TempDir dir: Path) {
        val w = warnings(dir, """
            import go.log.slog.Logger
            import go.log.slog.Record
            import go.log.slog.default

            fun main() {
                val log: Logger = default()
                log.info("m", 1, "k" to 1)
                val r = Record()
                r.add("k" to 1)
                val p: Pair<String, Int>? = null
                log.warn("m", p)
                val q = "k" to 1
                if (q.second > 0) log.error("m", q)
                run { log.debug("m", "a" to 1, "b" to 2) }
            }
        """)
        assertEquals(listOf("7:22", "9:11", "11:19", "13:38", "14:26"), w)
    }

    @Test
    fun `a Pair that may be a value, or that goes into another Go any, a user vararg or a list, is no warning`(@TempDir dir: Path) {
        val w = warnings(dir, """
            import go.fmt.sprintf
            import go.log.slog.Logger
            import go.log.slog.default

            fun <T> generic(log: Logger, x: T) = log.info("m", x, "k" to 1)
            fun mine(vararg xs: Any?) = xs.size

            fun main() {
                val log: Logger = default()
                val s: String? = "k"
                log.info("m", s, "k" to 1)
                log.info("m", "k", "a" to 1, "j", listOf("b" to 2))
                generic(log, "k")
                println(sprintf("%v", "k" to 1))
                println(mine("k" to 1))
            }
        """)
        assertEquals(emptyList<String>(), w)
    }

    @Test
    fun `a call in an inline function is reported once, where it is written`(@TempDir dir: Path) {
        val w = warnings(dir, """
            import go.log.slog.Logger
            import go.log.slog.default

            inline fun logIt(log: Logger, p: Pair<String, Int>) = log.info("m", p)

            fun main() {
                logIt(default(), "a" to 1)
                logIt(default(), "b" to 2)
            }
        """)
        assertEquals(listOf("4:69"), w)
    }
}
