package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-850 (ADR-0071): the application is called gokt. No text that gokt prints or writes for a user says "gokotlin", except as part of the name of a path, module,
 * package, id or link, which keep it. Read are the string literals of the product sources (help texts, messages, headers) and the whole text of the files that are
 * copied or shown as they are (templates of `gokt init`, plugin.xml).
 */
class ProgramNameTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))

    private val sources = listOf(
        "launcher/src/main", "cli/src/main", "compiler/goast/src/main", "compiler/frontend-bridge/src/main", "compiler/backend/src/main", "compiler/driver/src/main",
        "compiler/driver/src/shared", "gradle-plugin/src/main", "intellij-plugin/src/main", "bind", "rt", "stdlib/src", "stdlib/ext",
    )

    /** The parts of a text that are a name that stays. */
    private val names = listOf(
        """io(\\{0,2}\.)github(\\{0,2}\.)caspianvahagn((\\{0,2}\.)gokotlin)?""", // plugin ids
        """com\.github\.CaspianVahagn[\w./-]*""", // Maven coordinates
        """(github\.com/)?(CaspianVahagn|!caspian!vahagn)/gokotlin[\w/@.!-]*""", // modules, the repository
        """caspianvahagn\.github\.io/gokotlin[\w/#.-]*""", // the docs site
        """(?<![\w-])gokotlin\.[A-Za-z_*$][\w.$*]*""", """(?<![\w-])gokotlin\.(?=$|")""", // packages and their classes, ids like gokotlin.SetUp
        """(?<![\w-])gokotlin/[\w./-]*""", """[\w$}~>]/gokotlin\b""", // paths
        """(?<![\w-])gokotlin-[\w.-]+""", // artifacts, directories of the toolchain jar, files the IDE keeps
        """libs\.plugins\.gokotlin""", """(?<![\w-])gokotlin \{""", // the alias of a version catalog, the block of the Gradle plugin
    ).map { Regex(it) }

    /**
     * Where the old name alone is an identifier (a package root, a name that is stored or that users write): a part of the line that holds it, by file. Everything in
     * `compiler/` whose literal is just `gokotlin` compares package names.
     */
    private val identifiers = mapOf(
        "launcher/src/main/kotlin/Add.kt" to listOf("\"gokotlin\", \"java\""),
        "launcher/src/main/kotlin/SourceScan.kt" to listOf("SCAN_ROOTS"),
        "launcher/src/main/kotlin/Binding.kt" to listOf("\"GoBlankImport\"", "names[0] == \"gokotlin\""),
        "launcher/src/main/kotlin/Delegate.kt" to emptyList(),
        "launcher/src/main/kotlin/Tasks.kt" to listOf("g == \"gokotlin\""), // the task group of a Gradle plugin up to 0.22.2
        "launcher/src/main/kotlin/NativeExport.kt" to listOf("_0_22 = "), // the header up to 0.22.2, still recognised
        "gradle-plugin/src/main/kotlin/gokotlin/gradle/GokotlinPlugin.kt" to listOf("extensions.create(\"gokotlin\"", "findByName(\"gokotlin\")"),
        "intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktSdkType.kt" to listOf("const val TYPE_NAME", "const val OLD_NAME"),
        "intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktRunConfiguration.kt" to listOf("getId()"),
        "intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktDirectoryChoices.kt" to listOf("resolve(\"gokotlin\")"),
        "intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktStandalone.kt" to listOf("getNotificationGroup(\"gokotlin"),
        "intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktSyncMemory.kt" to listOf("getNotificationGroup(\"gokotlin"),
        "intellij-plugin/src/main/kotlin/gokotlin/intellij/GoktToolMissing.kt" to listOf("getNotificationGroup(\"gokotlin"),
        "intellij-plugin/src/main/resources/META-INF/plugin.xml" to listOf("<notificationGroup id=\"gokotlin"),
    )

    private class Text(val line: Int, val text: String)

    /** The string literals of Kotlin or Go source, comments skipped. A literal nested in a `${…}` of another one stays part of the outer one. */
    private fun literals(source: String): List<Text> {
        val out = ArrayList<Text>()
        var i = 0
        var line = 1
        fun skipTo(end: Int) {
            while (i < end && i < source.length) { if (source[i] == '\n') line++; i++ }
        }
        fun literalEnd(start: Int): Int {
            val raw = source.startsWith("\"\"\"", start)
            val quote = if (raw) "\"\"\"" else source[start].toString()
            var j = start + quote.length
            var depth = 0
            while (j < source.length) {
                if (!raw && source[start] != '`' && source[j] == '\\') { j += 2; continue }
                if (source.startsWith("\${", j)) { depth++; j += 2; continue }
                if (depth > 0 && source[j] == '"') { j = literalEnd(j); continue }
                if (depth > 0) { if (source[j] == '}') depth-- else if (source[j] == '{') depth++; j++; continue }
                if (source.startsWith(quote, j)) {
                    var end = j + quote.length
                    while (raw && source.getOrNull(end) == '"') end++ // a raw string that ends with quotes: the last three close it
                    return end
                }
                j++
            }
            return source.length
        }
        while (i < source.length) {
            val c = source[i]
            when {
                source.startsWith("//", i) -> skipTo(source.indexOf('\n', i).let { if (it < 0) source.length else it })
                source.startsWith("/*", i) -> skipTo(source.indexOf("*/", i + 2).let { if (it < 0) source.length else it + 2 })
                c == '\'' -> skipTo(source.indexOf('\'', if (source.getOrNull(i + 1) == '\\') i + 3 else i + 2).let { if (it < 0) source.length else it + 1 })
                c == '"' || c == '`' -> {
                    val end = literalEnd(i)
                    // a backquoted name of Kotlin is no text; a raw string of Go is
                    val quotes = if (source.startsWith("\"\"\"", i)) 3 else 1
                    out.add(Text(line, source.substring(i + quotes, maxOf(i + quotes, end - quotes))))
                    skipTo(end)
                }
                else -> skipTo(i + 1)
            }
        }
        return out
    }

    private fun texts(file: Path): List<Text> {
        val name = file.fileName.toString()
        return when {
            name.endsWith(".kt") || name.endsWith(".go") -> literals(Files.readString(file))
            name.endsWith(".tmpl") || name.endsWith(".xml") || name.endsWith(".properties") -> Files.readAllLines(file).mapIndexed { n, l -> Text(n + 1, l) }
            else -> emptyList()
        }
    }

    private fun offends(text: String): Boolean = names.fold(text) { t, r -> r.replace(t, " ") }.contains("gokotlin", ignoreCase = true)

    @Test
    fun `no text for a user says gokotlin`() {
        val found = ArrayList<String>()
        for (dir in sources) {
            val files = Files.walk(repo.resolve(dir)).use { s -> s.filter { Files.isRegularFile(it) }.sorted().toList() }
            for (file in files) {
                val path = repo.relativize(file).toString().replace('\\', '/')
                if (path.endsWith("_test.go") || "/testdata/" in path || "/build/" in path) continue
                val lines by lazy { Files.readAllLines(file) }
                for (t in texts(file)) {
                    if (!offends(t.text)) continue
                    if (path.startsWith("compiler/") && t.text == "gokotlin") continue
                    if (identifiers[path].orEmpty().any { it in lines[t.line - 1] }) continue
                    found.add("$path:${t.line}: ${t.text.trim()}")
                }
            }
        }
        assertEquals("", found.joinToString("\n"), "the application is called gokt (ADR-0071)")
    }

    @Test
    fun `the check reads literals and leaves names alone`() {
        val source = "// gokotlin\n/* \"gokotlin\" */\nval a = \"x \${f(\"}\")} gokotlin\"\nval c = '\"'\nval b = \"\"\"gokotlin\"\"\"\nval d = \"\"\"\"x\"\"\"\" // \"gokotlin\"\n"
        assertEquals(listOf(3, 5), literals(source).filter { offends(it.text) }.map { it.line })
        for (kept in listOf("import gokotlin.GoName", "github.com/CaspianVahagn/gokotlin/rt", "io.github.caspianvahagn.gokotlin", "gokotlin-stdlib/index.txt", "gokotlin {")) assertEquals(false, offends(kept), kept)
        for (said in listOf("gokotlin needs JDK 25", "the gokotlin.", "Gokotlin modules", "a gokotlin-like")) assertEquals(said != "a gokotlin-like" && said != "the gokotlin.", offends(said), said)
    }
}
