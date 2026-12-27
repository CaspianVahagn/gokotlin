package gokotlin.intellij

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

/** P-683: what the module of a gokotlin directory is made of, and the texts of the messages. */
class GoktStandalonePlanTest {
    @get:Rule val tmp = TemporaryFolder()

    private val base: Path by lazy { tmp.root.toPath().toRealPath() }
    private fun dir(path: String): Path = Files.createDirectories(base.resolve(path))

    @Test fun readsTheListsOfGoktBind() {
        val out = dir("out")
        assertNull("no run succeeded yet", GoktStandalonePlan.sources(out))
        val main = dir("p/src/main/kotlin")
        val test = dir("p/src/test/kotlin")
        val lib = dir("lib/src")
        Files.writeString(out.resolve("sources.txt"), "main\t$main\ntest\t$test\nfixtures\t$base/gone\nmain\trelative\nbroken\n")
        Files.writeString(out.resolve("dependencies.txt"), "$lib\n$base/gone\n")
        val s = GoktStandalonePlan.sources(out)!!
        assertEquals(listOf(GoktRoot(main), GoktRoot(test, test = true)), s.own)
        assertEquals(listOf(lib), s.libraries)
        Files.delete(out.resolve("dependencies.txt"))
        assertEquals(emptyList<Path>(), GoktStandalonePlan.sources(out)!!.libraries)
    }

    @Test fun theModuleHasThePathsOfTheIdeAndLeavesSourcesOfOthersToThem() {
        val real = dir("real/.genki")
        val main = dir("real/.genki/kt")
        val out = dir("out")
        dir("out/bindings"); dir("out/stdlib")
        val (free, gradle, sibling) = listOf("free", "gradle", "sibling").map(::dir)
        val seen = base.resolve("link/.genki")
        val spec = GoktStandalonePlan.spec(
            "gokt-genki", seen, real, out, GoktStandalonePlan.Sources(listOf(GoktRoot(main)), listOf(free, gradle, sibling)),
            ownerModule = { if (it == gradle) "outer.main" else null }, ownerSpec = { if (it == sibling) "gokt-lib" else null },
        )
        assertEquals(listOf(seen.resolve("kt"), free, out.resolve("bindings"), out.resolve("stdlib")).map { GoktRoot(it) }, spec.roots)
        assertEquals(listOf("outer.main"), spec.modules)
        assertEquals(listOf("gokt-lib"), spec.specs)
    }

    @Test fun moduleNames() {
        val p = Path.of("/w/my app")
        assertEquals("gokt-genki", GoktStandalonePlan.moduleName(p, p.resolve(".genki")))
        assertEquals("gokt-tools-x_1", GoktStandalonePlan.moduleName(p, p.resolve("tools/x_1")))
        assertEquals("gokt-my-app", GoktStandalonePlan.moduleName(p, p))
        assertEquals("gokt-b-i-b", GoktStandalonePlan.moduleName(p, p.resolve("<b>i</b>")))
        val specs = listOf("gokt-a", "gokt-b").map { GoktModuleSpec(it, emptyList()) }
        assertEquals(mapOf("gokt-a" to "gokt-a-2", "gokt-b" to "gokt-b"), GoktWorkspaceModules.names(specs, setOf("gokt-a")))
    }

    @Test fun aDirectoryNameIsTextInMessages() {
        val p = Path.of("/w")
        assertEquals("a b", GoktStandalonePlan.label(p, p.resolve("a\nb")))
        assertTrue(GoktStandalonePlan.label(p, p.resolve("x".repeat(200))).length < 90)
        assertEquals("&lt;a href=&#39;x&#39;&gt;&amp;<br>&quot;", GoktStandalonePlan.html("<a href='x'>&\n\""))
    }

    @Test fun failuresSayWhatToDo() {
        val old = GoktStandalonePlan.problem(2, "gokt: unknown option '--out' for gokt bind\n", "/usr/bin/gokt")
        assertTrue(old, "too old" in old && "Update it" in old && "/usr/bin/gokt" in old)
        assertEquals("gokt: no network", GoktStandalonePlan.problem(1, "gokt: no network\n\n", "gokt"))
        assertEquals("gokt bind ended with exit code 7.", GoktStandalonePlan.problem(7, " \n", "gokt"))
        val long = GoktStandalonePlan.problem(1, (1..50).joinToString("\n") { "line $it " + "x".repeat(1000) }, "gokt")
        assertTrue(long.startsWith("...") && "line 50" in long && long.length < 3000)
        assertFalse("line 1 " in long)
    }
}
