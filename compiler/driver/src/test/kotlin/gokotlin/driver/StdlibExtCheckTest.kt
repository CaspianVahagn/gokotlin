package gokotlin.driver

import gokotlin.frontend.ExtSources
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** `:stdlib:checkStdlibExt` (P-98, ADR-0038): every extension analyses with the stubs of its Go packages, and is all-inline. */
class StdlibExtCheckTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver
    private val bindings = NativeStubs(repo.resolve("build/test-bindings")) // P-260: the native gokt binds

    @Test
    fun `the extensions are packaged and name their Go packages`() {
        assertTrue("http" in ExtSources.names() && "concurrent" in ExtSources.names(), ExtSources.names().toString())
        for (s in ExtSources.sources()) assertTrue(s.goPackages.isNotEmpty(), "${s.path} has no '// gokt-ext-go:' header")
    }

    @Test
    fun `every declaration of an extension is inline`() {
        for (s in ExtSources.sources()) assertEquals(emptyList<String>(), ExtSources.notInline(s.text), s.path)
    }

    @Test
    fun `the all-inline rule flags a plain function, a class and an object`() {
        val bad = "package gokotlin.x\n\nimport a.b\n\ninline fun ok() {}\nfun plain() {}\nclass C\nobject O\n\n/** doc\n * fun fake() */\ninline val Int.v: Int get() = this\nval p = 1\n"
        assertEquals(listOf("6: fun plain() {}", "7: class C", "8: object O", "13: val p = 1"), ExtSources.notInline(bad))
    }

    @Test
    fun `the all-inline rule lets an external stub declaration through (P-99)`() {
        val text = "package gokotlin.x\n\n@GoName(name = \"Background\", pkg = \"context\", results = 1)\nexternal fun background(): Context\n\n@GoName(name = \"G\", pkg = \"p\")\nexternal class G {\n    fun go()\n}\nclass Plain\n"
        assertEquals(listOf("10: class Plain"), ExtSources.notInline(text))
    }

    @Test
    fun `every extension analyses with the stubs of its Go packages`(@TempDir dir: Path) {
        for (name in ExtSources.names()) {
            val kt = dir.resolve("use_$name.kt")
            Files.writeString(kt, "import gokotlin.$name.*\n\nfun main() {}\n")
            val stubs = bindings.stubsFor("ext_$name", listOf(kt))
            assertTrue(stubs.any { it.toString().contains("gokotlin-ext") }, stubs.toString())
            val r = Driver.compile(listOf(kt), dir.resolve("out_$name"), dir, stubs = stubs)
            assertTrue(r.ok, r.diagnostics.joinToString("\n") + (r.internalError ?: ""))
            // P-124: a program that imports an extension prints no warning from the shipped source (the stubs are the input, not the user's code)
            assertEquals(emptyList<String>(), extWarnings(r.diagnostics), "warnings in the shipped extension '$name'")
        }
    }

    @Test
    fun `no two extensions declare the same top-level name (P-162)`() {
        val owners = LinkedHashMap<String, MutableSet<String>>()
        for (src in ExtSources.sources()) for (key in topLevel(src.text)) owners.getOrPut(key.toString()) { sortedSetOf() } += src.name
        assertEquals(emptyMap<String, Set<String>>(), owners.filterValues { it.size > 1 }, "star-importing these extensions together makes the names ambiguous")
    }

    @Test
    fun `no extension repeats a function of the Go stubs it is analysed with (P-162)`(@TempDir dir: Path) {
        for (name in ExtSources.names()) {
            val kt = dir.resolve("use_$name.kt")
            Files.writeString(kt, "import gokotlin.$name.*\n\nfun main() {}\n")
            val stubs = bindings.stubsFor("ext_$name", listOf(kt)).filterNot { it.toString().contains("gokotlin-ext") }
            val goFuns = stubs.flatMap { topLevel(Files.readString(it)).filter { k -> k.receiver.isEmpty() && k.kind == "fun" }.map { k -> k to it.fileName.toString() } }
            val extFuns = ExtSources.sources().filter { it.name == name }.flatMap { topLevel(it.text) }.filter { it.receiver.isEmpty() && it.kind == "fun" }.toSet()
            val clashes = goFuns.filter { (k, _) -> k in extFuns }.map { (k, file) -> "$k (also in $file)" }
            assertEquals(emptyList<String>(), clashes, "gokotlin.$name repeats a Go function: `import go.<pkg>.*` next to `import gokotlin.$name.*` would be ambiguous")
        }
    }

    @Test
    fun `topLevel reads functions, extension properties and overloads by their parameter types`() {
        val text = "package x\n\n@GoName(name = \"B\", pkg = \"context\", results = 1)\nexternal fun background(): Context\npublic external fun background(): Context?\n" +
            "inline val Int.seconds: go.time.Duration get() = go.time.Second * this\ninline fun <T> Mutex.withLock(block: () -> T): T {\n    lock()\n}\n" +
            "inline fun listenAndServe(addr: String, configure: Server.() -> Unit) {}\npublic external fun listenAndServe(addr: String, handler: Handler?)\ntypealias A = B\n"
        assertEquals(
            listOf("fun background()", "fun background()", "val Int.seconds", "fun Mutex.withLock(()->T)", "fun listenAndServe(String,Server.()->Unit)", "fun listenAndServe(String,Handler)"),
            topLevel(text).map { it.toString() },
        )
    }

    @Test
    fun `a warning located in an extension file is found, one in a user file is not`() {
        val diagnostics = listOf(
            "/w/build/gokt/bindings/gokotlin-ext/http/Http.kt:42:28: warning: Unnecessary non-null assertion (!!) on a non-null receiver of type 'ServeMux'.",
            "src/main/kotlin/Main.kt:125:27: warning: Unnecessary non-null assertion (!!) on a non-null receiver of type 'Decoder'.",
            "/w/build/gokt/bindings/gokotlin-ext/http/Http.kt:3:1: error: not a warning",
        )
        assertEquals(listOf(diagnostics[0]), extWarnings(diagnostics))
    }

    /** The warnings of [diagnostics] whose file is a shipped extension source (`<bindings>/gokotlin-ext/<name>/<File>.kt`). */
    private fun extWarnings(diagnostics: List<String>): List<String> = diagnostics.filter { EXT_WARNING.containsMatchIn(it) }

    /** A top-level function or property of a source, as far as overload resolution tells it apart: kind, receiver, name and (functions) the parameter types. */
    private data class Decl(val kind: String, val receiver: String, val name: String, val params: String) {
        override fun toString() = "$kind ${if (receiver.isEmpty()) "" else "$receiver."}$name${if (kind == "fun") "($params)" else ""}"
    }

    /**
     * The top-level `fun` and `val`/`var` declarations of [text] (column 0, one line each, as the extensions and the stubs write them). Types are compared as text
     * without package qualifiers, spaces and `?` (`Context` and `Context?` take the same arguments), so a key is shared exactly when the two would be ambiguous
     * for a call with the same arguments, up to aliases.
     */
    private fun topLevel(text: String): List<Decl> = text.lines().mapNotNull { line ->
        val m = DECL.find(line) ?: return@mapNotNull null
        val (kind, receiver, name) = m.destructured
        val params = if (kind == "fun") paramTypes(line.substring(m.range.last + 1)) else ""
        Decl(if (kind == "var") "val" else kind, unqualified(receiver), name, params)
    }

    /** The parameter types of the list that starts at the `(` [rest] begins with: `(addr: String, h: Handler?)` is `String,Handler`. */
    private fun paramTypes(rest: String): String {
        if (!rest.startsWith("(")) return ""
        val arrow = '\u2192' // `->` is not a closing `>`
        var depth = 0
        val params = ArrayList<String>()
        val cur = StringBuilder()
        for (c in rest.replace("->", arrow.toString())) {
            if (c == '(' || c == '<') { depth++; if (depth == 1) continue }
            if (c == ')' || c == '>') { depth--; if (depth == 0) break }
            if (c == ',' && depth == 1) { params += cur.toString(); cur.clear(); continue }
            cur.append(c)
        }
        params += cur.toString()
        return params.map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString(",") { p -> unqualified(p.substringAfter(':').substringBefore(" = ").replace(arrow.toString(), "->")) }
    }

    private fun unqualified(type: String): String = type.replace(Regex("""\b[a-z]\w*\.(?=[\w(])"""), "").replace(Regex("""\s+"""), "").replace("?", "")

    private companion object {
        val EXT_WARNING = Regex("""gokotlin-ext/\S+\.kt:\d+:\d+: warning: """)
        val DECL = Regex("""^(?:(?:public|inline|external|operator|infix)\s+)*(fun|val|var)\s+(?:<[^>]*>\s+)?(?:([\w.<>?*, ]+?)\.)?(\w+)""")
    }
}
