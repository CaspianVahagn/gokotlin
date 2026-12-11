package gokotlin.cli

import gokotlin.driver.ProjectConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * `gokt add app|lib <name> --move-root <dir>` (P-174): the root project moves into `<dir>/`, the root becomes a workspace, the files that name paths are rewritten, and a refusal writes
 * nothing. The text rewrites are table-checked here and in the launcher's `MoveRootTest`; the native launcher writes the same files (launcherCheck); the Gradle side is GokotlinPluginTest.
 */
class MoveRootTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val env = System.getenv() + mapOf("GOKT_BIND_DIR" to repo.resolve("bind").toString(), "GOPROXY" to "off", "GOFLAGS" to "-mod=mod")

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    private fun gokt(dir: Path, vararg args: String): Triple<Int, String, String> {
        val out = Captured(); val err = Captured()
        val code = Cli.execute(args.toList(), dir, out.stream, err.stream, programOut = out.bytes, env = env)
        return Triple(code, out.toString(), err.toString())
    }

    private fun ok(dir: Path, vararg args: String): String {
        val (code, out, err) = gokt(dir, *args)
        assertEquals(0, code, "gokt ${args.joinToString(" ")}:\n$out\n$err")
        return out
    }

    /** Every file below [dir] (also gen/ and build/) with its bytes. */
    private fun snapshot(dir: Path): Map<String, String> = Files.walk(dir).use { s ->
        s.filter { Files.isRegularFile(it) }.sorted().toList().associate { dir.relativize(it).toString() to Files.readString(it, Charsets.ISO_8859_1) }
    }

    private fun read(p: Path) = Files.readString(p)

    @Test
    fun `a single project moves into a directory, the root becomes a workspace and both programs run (P-174)`(@TempDir tmp: Path) {
        ok(tmp, "init", "app0", "--module", "example.com/app0", "--local-rt", repo.resolve("rt").toString())
        val root = tmp.resolve("app0")
        ok(root, "build")
        val before = snapshot(root)
        val oldBuild = read(root.resolve("build.gradle.kts"))

        val out = ok(root, "add", "app", "app1", "--move-root", "app0/")
        assertTrue(out.contains("gokt: moved the root project into app0/: go.mod, gokt.yaml, src, gen, build\n"), out)
        assertTrue(out.contains("gokt: settings.gradle.kts: include(\"app0\"), include(\"app1\")\n"), out)
        assertTrue(out.contains("gokt: go.work: created, use ./app0, use ./app1\n"), out)
        for (f in listOf("go.mod", "gokt.yaml", "src", "gen", ".run/goktRun.run.xml", ".run/goktDebug.run.xml")) assertFalse(Files.exists(root.resolve(f)), "$f left in the root")
        // the moved files are byte for byte the old ones (gen/ and the build digest too), apart from the build script
        val after = snapshot(root)
        for ((k, v) in before) if (k.startsWith("src/") || k.startsWith("gen/") || k.startsWith("build/") || k in listOf("go.mod", "gokt.yaml")) assertEquals(v, after["app0/$k"], k)
        // the build script is split: the root declares the plugin, the project applies it with the old configuration
        assertEquals("// The gokotlin plugin of every project of this workspace: declared here once, each project applies it without a version (gokt add --move-root wrote this file).\n" +
            "plugins {\n    id(\"io.github.caspianvahagn.gokotlin\") apply false\n}\n", read(root.resolve("build.gradle.kts")))
        assertEquals(oldBuild, read(root.resolve("app0/build.gradle.kts")))
        assertEquals(listOf("include(\"app0\")", "include(\"app1\")"), read(root.resolve("settings.gradle.kts")).lines().filter { it.startsWith("include(") })
        assertEquals(listOf("use ./app0", "use ./app1"), read(root.resolve("go.work")).lines().filter { it.startsWith("use ") })
        assertTrue(read(root.resolve("gradle.properties")).endsWith("\n# gokt add: the Go module path of a new project is <this prefix>/<name>\ngokt.modulePrefix=example.com/app0\n"))
        // the run configurations of the root are the project's, named like the ones gokt add writes
        val run = read(root.resolve(".run/app0-goktRun.run.xml"))
        assertTrue(run.contains("name=\"app0 goktRun\"") && run.contains("<option value=\":app0:goktRun\" />"), run)
        assertTrue(read(root.resolve(".run/app0-goktDebug.run.xml")).contains("<option value=\":app0:goktDebug\" />"))
        assertEquals("module example.com/app0/app1", read(root.resolve("app1/go.mod")).lines().first())

        // both programs build and run from their directories; the moved one is up to date (its inputs did not change)
        val (code, _, err) = gokt(root.resolve("app0"), "build")
        assertEquals(0, code, err)
        assertTrue(err.contains("gen/ is up to date"), err)
        assertTrue(ok(root.resolve("app0"), "run").contains("HELLO, GOKOTLIN"))
        assertTrue(ok(root.resolve("app1"), "run").contains("HELLO, GOKOTLIN"))
        assertTrue(ok(root.resolve("app0"), "test").contains("example.com/app0/gen/cmd/app0"))
        assertEquals(1, gokt(root, "build").first, "the root is no project any more")

        // a second --move-root has nothing to move
        val snap = snapshot(root)
        val again = gokt(root, "add", "lib", "core", "--move-root", "app2")
        assertEquals(1, again.first)
        assertTrue(again.third.contains("has no go.mod: the root of this build is no project") && again.third.contains("nothing was written"), again.third)
        assertEquals(snap, snapshot(root))
    }

    @Test
    fun `paths that point into or out of the moved project are rewritten in every project of the build (P-174)`(@TempDir tmp: Path) {
        val root = Files.createDirectories(tmp.resolve("shop"))
        Files.writeString(root.resolve("settings.gradle.kts"), "rootProject.name = \"shop\"\n\npluginManagement {\n    includeBuild(\"${repo.resolve("gradle-plugin")}\")\n}\n")
        val build = "plugins {\n    alias(libs.plugins.gokotlin) // the plugin\n    base\n}\n\ngokotlin {\n    goktHome = file(\"${repo.resolve("cli/build/install/gokt")}\")\n    bindDir = file(\"../gokotlin/bind\")\n}\n\n" +
            "tasks.register<Copy>(\"docs\") { from(file(\"docs/a.md\")); from(rootProject.file(\"x\")); from(file(\"src/main/kotlin\")); from(file(\"\$rootDir/y\")) }\n"
        Files.writeString(root.resolve("build.gradle.kts"), build)
        Files.createDirectories(root.resolve("gradle"))
        Files.writeString(root.resolve("gradle/libs.versions.toml"), "[plugins]\ngokotlin = { id = \"io.github.caspianvahagn.gokotlin\", version = \"v0.9.0\" }\n")
        Files.writeString(root.resolve("go.mod"), "module example.com/shop\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace (\n\tgithub.com/CaspianVahagn/gokotlin/rt => ../gokotlin/rt // the checkout\n\texample.com/x => example.com/y v1.0.0\n)\n")
        Files.writeString(root.resolve("gokt.yaml"), "# the shop\nsource: \"src/main/kotlin\" # sources\n")
        Files.createDirectories(root.resolve("src/main/kotlin/shop"))
        Files.writeString(root.resolve("src/main/kotlin/shop/Shop.kt"), "package shop\n\nfun shop() = \"shop\"\n")
        Files.writeString(root.resolve(".gitignore"), "gen/\n/build/\n/src/main/kotlin/secret.kt\n!/gokt.yaml\n/README.md\n")
        Files.writeString(root.resolve("gradle.properties"), "org.gradle.caching=true")
        Files.createDirectories(root.resolve(".run"))
        val mine = "<component name=\"ProjectRunConfigurationManager\">\n  <configuration default=\"false\" name=\"my tests\" type=\"GradleRunConfiguration\" factoryName=\"Gradle\">\n" +
            "    <option value=\"goktTest\" />\n    <option value=\":other:goktTest\" />\n    <option value=\"build\" />\n  </configuration>\n</component>\n"
        Files.writeString(root.resolve(".run/mine.run.xml"), mine)
        Files.writeString(root.resolve(".run/notes.xml"), "<option value=\"goktRun\" />\n")
        // the root is a library, an app of the build uses it
        ok(root, "add", "app", "web", "--uses", ".")
        Files.writeString(root.resolve("web/go.mod"), read(root.resolve("web/go.mod")) + "\nreplace example.com/shop => ../\n")
        assertEquals(listOf(".."), ProjectConfig.parse(read(root.resolve("web/gokt.yaml"))).dependencies.map { it.path })
        // a nested project that the settings place with projectDir (added by hand), also pointing at the root
        Files.createDirectories(root.resolve("examples/x"))
        Files.writeString(root.resolve("examples/x/go.mod"), "module example.com/shop/x\n\ngo 1.26\n\nreplace example.com/shop => ../..\n")
        Files.writeString(root.resolve("examples/x/gokt.yaml"), "dependencies:\n  - path: ../../ # the root\n")

        val out = ok(root, "add", "app", "cli", "--uses", "lib", "--move-root", "lib")
        assertTrue(out.contains("uses lib"), out)
        assertEquals("// The gokotlin plugin of every project of this workspace: declared here once, each project applies it without a version (gokt add --move-root wrote this file).\n" +
            "plugins {\n    alias(libs.plugins.gokotlin) apply false\n}\n", read(root.resolve("build.gradle.kts")))
        assertEquals("plugins {\n    id(\"io.github.caspianvahagn.gokotlin\") // the plugin\n    base\n}\n\ngokotlin {\n    goktHome = file(\"${repo.resolve("cli/build/install/gokt")}\")\n    bindDir = file(\"../../gokotlin/bind\")\n}\n\n" +
            "tasks.register<Copy>(\"docs\") { from(file(\"../docs/a.md\")); from(rootProject.file(\"x\")); from(file(\"src/main/kotlin\")); from(file(\"\$rootDir/y\")) }\n", read(root.resolve("lib/build.gradle.kts")))
        assertEquals("module example.com/shop\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace (\n\tgithub.com/CaspianVahagn/gokotlin/rt => ../../gokotlin/rt // the checkout\n\texample.com/x => example.com/y v1.0.0\n)\n", read(root.resolve("lib/go.mod")))
        assertEquals("# the shop\nsource: \"src/main/kotlin\" # sources\n", read(root.resolve("lib/gokt.yaml")))
        // the app that used the root uses its new directory
        assertEquals(listOf("../lib"), ProjectConfig.parse(read(root.resolve("web/gokt.yaml"))).dependencies.map { it.path })
        assertTrue(read(root.resolve("web/go.mod")).endsWith("\nreplace example.com/shop => ../lib\n"), read(root.resolve("web/go.mod")))
        assertEquals(listOf("../lib"), ProjectConfig.parse(read(root.resolve("cli/gokt.yaml"))).dependencies.map { it.path })
        assertEquals("module example.com/shop/x\n\ngo 1.26\n\nreplace example.com/shop => ../../lib\n", read(root.resolve("examples/x/go.mod")))
        assertEquals("dependencies:\n  - path: ../../lib # the root\n", read(root.resolve("examples/x/gokt.yaml")))
        assertEquals("gen/\n/build/\n/lib/build/\n/src/main/kotlin/secret.kt\n/lib/src/main/kotlin/secret.kt\n!/gokt.yaml\n!/lib/gokt.yaml\n/README.md\n", read(root.resolve(".gitignore")))
        assertEquals("org.gradle.caching=true\n\n# gokt add: the Go module path of a new project is <this prefix>/<name>\ngokt.modulePrefix=example.com/shop\n", read(root.resolve("gradle.properties")))
        assertEquals(mine.replace("\"goktTest\"", "\":lib:goktTest\""), read(root.resolve(".run/mine.run.xml")))
        assertEquals("<option value=\"goktRun\" />\n", read(root.resolve(".run/notes.xml")), "not a run configuration")
        assertEquals(listOf("use ./lib", "use ./web", "use ./cli"), read(root.resolve("go.work")).lines().filter { it.startsWith("use ") })
        assertTrue(out.contains("gokt: go.work: use . is use ./lib, use ./cli\n"), out)
        assertEquals("module example.com/shop/cli", read(root.resolve("cli/go.mod")).lines().first())
    }

    @Test
    fun `a move that cannot be done safely is refused and writes nothing (P-174)`(@TempDir tmp: Path) {
        ok(tmp, "init", "app0", "--module", "example.com/app0", "--gokt-version", "0.9.0")
        val root = tmp.resolve("app0")
        fun refused(code: Int, message: String, vararg args: String) {
            val snap = snapshot(root)
            val r = gokt(root, *args)
            assertEquals(code, r.first, "${args.toList()}: ${r.third}")
            assertTrue(r.third.contains(message), "${args.toList()}: ${r.third}")
            assertEquals(snap, snapshot(root), "${args.toList()} wrote something")
        }
        refused(2, "'src' is a directory of the build", "add", "app", "app1", "--move-root", "src")
        refused(2, "'a/b' is not a project name", "add", "app", "app1", "--move-root", "a/b")
        refused(2, "need different directories", "add", "app", "app1", "--move-root", "app1")
        refused(2, "--uses, --module and --move-root are for gokt add app|lib", "add", "dep", ".", "core", "--move-root", "x")
        refused(1, "--uses .: with --move-root the root project is app0/, name it: --uses app0", "add", "app", "app1", "--uses", ".", "--move-root", "app0")
        refused(1, "--uses app0: the root project is a program", "add", "app", "app1", "--uses", "app0", "--move-root", "app0")
        Files.createDirectories(root.resolve("docs"))
        refused(1, "--move-root docs: docs exists", "add", "app", "app1", "--move-root", "docs")
        Files.writeString(root.resolve("docs/gen.go"), "package docs\n")
        refused(1, "--move-root: docs/gen.go is Go code of the root module, which gokt does not move", "add", "app", "app1", "--move-root", "app0")
        Files.delete(root.resolve("docs/gen.go"))
        // a Go file of a nested module is not the root's
        Files.writeString(root.resolve("docs/go.mod"), "module x\n"); Files.writeString(root.resolve("docs/x.go"), "package x\n")

        val build = read(root.resolve("build.gradle.kts"))
        for (bad in listOf(
            build.replace("version \"v0.9.0\"", "version goktVersion"),
            build.replace("version \"v0.9.0\"", "version \"\$v\""),
            build + "\nallprojects { }\n",
            build.replace("plugins {", "plugins {\n    id(\"io.github.caspianvahagn.gokotlin\") version \"v0.9.0\" apply false"),
            build.replace("version \"v0.9.0\"", "version \"v0.9.0\" apply false"),
            build.replace("id(\"io.github.caspianvahagn.gokotlin\") version \"v0.9.0\"", "id(\"io.github.caspianvahagn.gokotlin\") version \"v0.9.0\"; base"),
            "",
        )) {
            if (bad.isEmpty()) Files.delete(root.resolve("build.gradle.kts")) else Files.writeString(root.resolve("build.gradle.kts"), bad)
            refused(1, "build.gradle.kts cannot be split safely", "add", "app", "app1", "--move-root", "app0")
        }
        Files.writeString(root.resolve("build.gradle.kts"), build)
        Files.writeString(root.resolve("settings.gradle.kts"), read(root.resolve("settings.gradle.kts")) + BuildFiles.END + "\n")
        refused(1, "settings.gradle.kts: the markers", "add", "app", "app1", "--move-root", "app0")
        Files.writeString(root.resolve("settings.gradle.kts"), read(root.resolve("settings.gradle.kts")).removeSuffix(BuildFiles.END + "\n"))
        Files.writeString(root.resolve("gokt.yaml"), "source: .\n")
        refused(1, "--move-root: source: . is the root directory itself", "add", "app", "app1", "--move-root", "app0")
        Files.writeString(root.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        // and it goes through once the problems are gone
        assertTrue(ok(root, "add", "lib", "core", "--move-root", "app0").contains("moved the root project into app0/"))
        assertTrue(read(root.resolve("build.gradle.kts")).contains("id(\"io.github.caspianvahagn.gokotlin\") version \"v0.9.0\" apply false"))
        assertTrue(read(root.resolve("app0/build.gradle.kts")).startsWith("plugins {\n    id(\"io.github.caspianvahagn.gokotlin\")\n}\n"))
        assertTrue(Files.isRegularFile(root.resolve("docs/x.go")))
    }

    @Test
    fun `the text rewrites of the move keep every other byte`() {
        val id = "id(\"io.github.caspianvahagn.gokotlin\")"
        assertEquals(Pair("ROOT($id version \"v1\" apply false)", "plugins { $id } // pinned\n"),
            MoveRoot.splitBuild("plugins { $id version \"v1\" } // pinned\n", "")?.let { Pair(rootLine(it.first), it.second) })
        assertEquals(Pair("ROOT($id apply false)", "plugins {\r\n    $id\r\n    base\r\n}\r\n"), MoveRoot.splitBuild("plugins {\r\n    $id\r\n    base\r\n}\r\n", "")?.let { Pair(rootLine(it.first), it.second) })
        val catalog = "[plugins]\n\"gokt-plugin\" = { id = \"io.github.caspianvahagn.gokotlin\", version = \"v2\" }\n"
        assertEquals(Pair("ROOT(alias(libs.plugins.gokt.plugin) apply false)", "plugins {\n    $id\n}\n"), MoveRoot.splitBuild("plugins {\n    alias(libs.plugins.gokt.plugin)\n}\n", catalog)?.let { Pair(rootLine(it.first), it.second) })
        assertNull(MoveRoot.splitBuild("plugins {\n    alias(libs.plugins.other)\n}\n", catalog), "an alias of another plugin")
        assertNull(MoveRoot.splitBuild("plugins {\n    // $id\n}\n", ""), "a comment is no declaration")
        assertNull(MoveRoot.splitBuild("subprojects { }\nplugins { $id }\n", ""))

        assertEquals("dependencies:\n  - path: \"../../lib\" # outside\n  - module: x@v1\n  -   path:   '../core'\n",
            MoveRoot.rewriteYamlPaths("dependencies:\n  - path: \"../lib\" # outside\n  - module: x@v1\n  -   path:   './core'\n", false) { if (it == "../lib") "../../lib" else if (it == "./core") "../core" else null })
        assertEquals("source: a\npath: x\n", MoveRoot.rewriteYamlPaths("source: s\npath: x\n", true) { "a" }, "a top-level path: is no dependency")
        assertEquals("replace a => ../x\r\nreplace (\r\n\tb v1 => ../y // c\r\n\tc => d v2\r\n)\r\n",
            MoveRoot.rewriteGoModReplaces("replace a => ./x\r\nreplace (\r\n\tb v1 => ./y // c\r\n\tc => d v2\r\n)\r\n") { "../" + it.removePrefix("./") })
        assertEquals("file(\"N\") project.file(\"N\") layout.projectDirectory.file(\"N\") rootProject.file(\"o\") myfile(\"o\") buildDirectory.file(\"o\") file(\"\$x\") file(\"\")",
            MoveRoot.rewriteFileCalls("file(\"o\") project.file(\"o\") layout.projectDirectory.file(\"o\") rootProject.file(\"o\") myfile(\"o\") buildDirectory.file(\"o\") file(\"\$x\") file(\"\")") { "N" })
        assertEquals("go 1.26\n\nuse (\n\t./d // the root\n\t./core\n)\n", MoveRoot.goWorkMoved("go 1.26\n\nuse (\n\t. // the root\n\t./core\n)\n", "d"))
        assertEquals("use ./d\r\nuse ./x\r\n", MoveRoot.goWorkMoved("use ./\r\nuse ./x\r\n", "d"))
        assertEquals("<configuration default=\"false\" name=\"d goktRun\" type=\"GradleRunConfiguration\">\n<option value=\":d:goktRun\" />\n<option value=\"goktRunner x\" />\n",
            MoveRoot.rewriteRunConfiguration("<configuration default=\"false\" name=\"goktRun\" type=\"GradleRunConfiguration\">\n<option value=\"goktRun\" />\n<option value=\"goktRunner x\" />\n", "d"))
        assertEquals("a/\n/gen\n/d/gen\n#/src\n", MoveRoot.gitignoreCopies("a/\n/gen\n#/src\n", "d", listOf("gen", "src")))
        assertEquals("/gen\n/d/gen\n", MoveRoot.gitignoreCopies("/gen\n/d/gen\n", "d", listOf("gen")), "a copy that is there already is not added again")

        val root = Path.of("/w")
        val moved = listOf("go.mod", "src")
        val newBase = root.resolve("d")
        assertEquals("../core", MoveRoot.remap(root, "d", moved, root, newBase, "./core", false))
        assertEquals("../core", MoveRoot.remap(root, "d", moved, root, newBase, "core", false))
        assertEquals(null, MoveRoot.remap(root, "d", moved, root, newBase, "src/main/kotlin", false))
        assertEquals("../../x", MoveRoot.remap(root, "d", moved, root, newBase, "../x", true))
        assertEquals("../d", MoveRoot.remap(root, "d", moved, root.resolve("web"), root.resolve("web"), "..", false))
        assertEquals("../d", MoveRoot.remap(root, "d", moved, root.resolve("web"), root.resolve("web"), "../", true))
        assertEquals("../d/src/x", MoveRoot.remap(root, "d", moved, root.resolve("web"), root.resolve("web"), "../src/x", true))
        assertEquals(null, MoveRoot.remap(root, "d", moved, root.resolve("web"), root.resolve("web"), "../other", true))
        assertEquals("/w/d/src", MoveRoot.remap(root, "d", moved, root, newBase, "/w/src", false))
        assertEquals(null, MoveRoot.remap(root, "d", moved, root, newBase, "/elsewhere", false))
    }

    /** The plugin line of a split root script, `ROOT(<line>)`, after checking the text around it. */
    private fun rootLine(text: String): String {
        val lines = text.lines()
        assertEquals("plugins {", lines[1]); assertEquals("}", lines[3]); assertEquals("", lines[4]); assertEquals(5, lines.size)
        return "ROOT(${lines[2].trim()})"
    }
}
