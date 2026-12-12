package gokotlin.cli

import gokotlin.driver.ProjectConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * `gokt init --workspace` and `gokt add` (P-169, P-170) through `gokt-jvm`, which runs the native gokt (P-252d; GOKT_NATIVE of the test task): the files, the refusals that change
 * nothing, and `gokt build` / `gokt run` of the JVM compiler inside each project. The Gradle side (`./gradlew :app-a:goktRun goktTest`) is GokotlinPluginTest in gradle-plugin.
 */
class AddTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val env = System.getenv() + mapOf("GOKT_BIND_DIR" to repo.resolve("bind").toString(), "GOPROXY" to "off", "GOFLAGS" to "-mod=mod")

    // the markers of `gokt add` (launcher/src/main/kotlin/BuildFiles.kt)
    private val BEGIN = "// gokt:projects begin"
    private val END = "// gokt:projects end"
    private val SETTINGS_INTRO = "// gokotlin projects of this build: gokt add writes the include lines between the markers; keep them."

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    /** Runs `gokt <args>` in [dir]; (exit code, stdout, stderr). The output of a program goes to stdout too. */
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

    private fun snapshot(dir: Path): Map<String, String> = Files.walk(dir).use { s ->
        s.filter { Files.isRegularFile(it) && !it.toString().contains("/build/") && !it.toString().contains("/gen/") }.sorted()
            .toList().associate { dir.relativize(it).toString() to Files.readString(it, Charsets.ISO_8859_1) }
    }

    private fun read(p: Path) = Files.readString(p)

    @Test
    fun `a workspace with a library and two apps, files, markers, refusals, and gokt run in each app (P-169)`(@TempDir tmp: Path) {
        ok(tmp, "init", "ws", "--workspace", "--local-rt", repo.resolve("rt").toString())
        val ws = tmp.resolve("ws")
        for (f in listOf("settings.gradle.kts", "build.gradle.kts", "go.work", "gradle.properties", ".gitignore", "README.md", "gradlew")) assertTrue(Files.isRegularFile(ws.resolve(f)), f)
        for (f in listOf("go.mod", "gokt.yaml", "src", ".run")) assertFalse(Files.exists(ws.resolve(f)), "no $f at the root of a workspace")
        assertTrue(read(ws.resolve("build.gradle.kts")).contains("id(\"io.github.caspianvahagn.gokotlin\") apply false"))
        assertTrue(read(ws.resolve("gradle.properties")).contains("gokt.modulePrefix=example.com/ws"))

        val core = ok(ws, "add", "lib", "core")
        assertTrue(core.contains("created the library core") && core.contains("module example.com/ws/core"), core)
        ok(ws, "add", "app", "app-a", "--uses", "core")
        ok(ws.resolve("core/src"), "add", "app", "app-b", "--uses=core") // from a subdirectory of the build
        assertEquals(listOf("include(\"core\")", "include(\"app-a\")", "include(\"app-b\")"), read(ws.resolve("settings.gradle.kts")).lines().filter { it.startsWith("include(") })
        assertEquals(listOf("use ./core", "use ./app-a", "use ./app-b"), read(ws.resolve("go.work")).lines().filter { it.startsWith("use ") })
        assertEquals("module example.com/ws/app-a", read(ws.resolve("app-a/go.mod")).lines().first())
        val config = ProjectConfig.parse(read(ws.resolve("app-a/gokt.yaml")))
        assertEquals("app_a", config.program)
        assertEquals(listOf("../core"), config.dependencies.map { it.path })
        assertEquals(null, ProjectConfig.parse(read(ws.resolve("core/gokt.yaml"))).program)
        assertTrue(read(ws.resolve("core/src/main/kotlin/core/Library.kt")).startsWith("package core\n"))
        assertTrue(read(ws.resolve(".run/app-a-goktRun.run.xml")).contains("<option value=\":app-a:goktRun\" />"))
        assertTrue(read(ws.resolve(".run/app-a-goktDebug.run.xml")).contains("name=\"app-a goktDebug\""))
        assertFalse(Files.exists(ws.resolve(".run/core-goktRun.run.xml")), "a library has nothing to run")

        // repeated and refused commands change no file
        val before = snapshot(ws)
        val again = gokt(ws, "add", "app", "app-a")
        assertEquals(1, again.first); assertTrue(again.third.contains("app-a exists"), again.third)
        assertEquals(2, gokt(ws, "add", "lib", "fun").first)
        assertEquals(1, gokt(ws, "add", "app", "x", "--uses", "app-a").first, "a program is no library")
        assertEquals(1, gokt(ws, "add", "dep", "core", "app-a").first, "a library lists no path: dependencies")
        assertTrue(ok(ws, "add", "dep", "app-a", "core").contains("lists core already"))
        assertEquals(2, gokt(ws, "add", "lib").first)
        assertEquals(before, snapshot(ws))
        Files.writeString(ws.resolve("go.work"), read(ws.resolve("go.work")) + BEGIN + "\n")
        val broken = snapshot(ws)
        val refused = gokt(ws, "add", "lib", "util")
        assertEquals(1, refused.first); assertTrue(refused.third.contains("add by hand:\n  use ./util") && refused.third.contains("nothing was written"), refused.third)
        assertEquals(broken, snapshot(ws))

        // the apps run with gokt inside their directories, the library's tests with gokt test; one app calls the library
        Files.writeString(ws.resolve("app-a/src/main/kotlin/Main.kt"), "import core.greeting\n\nfun main() {\n    println(greeting(\"app-a\"))\n}\n")
        assertEquals("hello, app-a\n", ok(ws.resolve("app-a"), "run").lines().last { it.isNotEmpty() } + "\n")
        assertTrue(ok(ws.resolve("app-b"), "run").contains("HELLO, GOKOTLIN"))
        assertTrue(ok(ws.resolve("core"), "test").contains("ok  \texample.com/ws/core/gen/core"))
    }

    @Test
    fun `a single project grows, the root stays as it is, the new projects sit next to it (P-170)`(@TempDir tmp: Path) {
        ok(tmp, "init", "app0", "--module", "example.com/app0", "--local-rt", repo.resolve("rt").toString())
        val root = tmp.resolve("app0")
        ok(root, "build")
        fun gen() = Files.walk(root.resolve("gen")).use { s -> s.filter { Files.isRegularFile(it) }.sorted().toList().associate { root.relativize(it).toString() to read(it) } }
        val gen = gen()
        val digest = read(root.resolve("build/gokt/last-build"))
        val rootFiles = snapshot(root)

        ok(root, "add", "lib", "core")
        ok(root, "add", "app", "app1", "--uses", "core")
        assertEquals(listOf("use .", "use ./core", "use ./app1"), read(root.resolve("go.work")).lines().filter { it.startsWith("use ") })
        assertTrue(read(root.resolve("go.work")).startsWith("go 1.26\n"))
        assertEquals(rootFiles["settings.gradle.kts"] + "\n${SETTINGS_INTRO}\n${BEGIN}\ninclude(\"core\")\ninclude(\"app1\")\n${END}\n", read(root.resolve("settings.gradle.kts")))
        // the files of the root project are the same, apart from the build files that list the projects
        val changed = snapshot(root).filter { (k, v) -> rootFiles[k] != null && rootFiles[k] != v }.keys
        assertEquals(setOf("settings.gradle.kts"), changed)
        assertEquals("module example.com/app0/core", read(root.resolve("core/go.mod")).lines().first())

        // the root builds as before: nothing to do, the same gen/, and none of the new projects' sources in it
        val (code, _, err) = gokt(root, "build")
        assertEquals(0, code, err)
        assertTrue(err.contains("gen/ is up to date"), err)
        assertEquals(gen, gen()); assertEquals(digest, read(root.resolve("build/gokt/last-build")))
        assertEquals("HELLO, GOKOTLIN\n", ok(root, "run").lines().last { it.isNotEmpty() } + "\n")
        assertTrue(ok(root.resolve("app1"), "run").contains("HELLO, GOKOTLIN"))
        assertTrue(ok(root, "test").contains("example.com/app0/gen/cmd/app0"))

        // the root as a dependency: refused while it is a program; `add dep .` makes the root use a library
        assertEquals(1, gokt(root, "add", "app", "app2", "--uses", ".").first)
        assertTrue(ok(root, "add", "dep", ".", "core").contains("gokt.yaml: dependencies: - path: ./core"))
        assertEquals(listOf("./core"), ProjectConfig.parse(read(root.resolve("gokt.yaml"))).dependencies.map { it.path })
        Files.writeString(root.resolve("src/main/kotlin/Main.kt"), "import core.greeting\n\nfun main() {\n    println(greeting(\"app0\"))\n}\n")
        assertTrue(ok(root, "run").contains("hello, app0"))
    }

    @Test
    fun `a hand-written project keeps its comments, its own settings and its plugin declaration (P-170)`(@TempDir tmp: Path) {
        val root = Files.createDirectories(tmp.resolve("shop"))
        val settings = """
            // hand-written: the shop
            rootProject.name = "shop"

            pluginManagement {
                includeBuild("${repo.resolve("gradle-plugin")}")
                repositories { gradlePluginPortal(); mavenCentral() }
            }
            include("tools") // an existing project
        """.trimIndent() + "\n"
        Files.writeString(root.resolve("settings.gradle.kts"), settings)
        Files.writeString(root.resolve("build.gradle.kts"), "plugins {\n    alias(libs.plugins.gokotlin)\n}\n")
        Files.createDirectories(root.resolve("gradle"))
        Files.writeString(root.resolve("gradle/libs.versions.toml"), "[plugins]\ngokotlin = { id = \"io.github.caspianvahagn.gokotlin\" }\n")
        Files.writeString(root.resolve("go.mod"), "module example.com/shop\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val yaml = "# the shop's settings\nsource: src/main/kotlin # sources\n\ndependencies:   # libraries\n  # nothing yet\n\nbind:\n  transitive: true # keep\n"
        Files.writeString(root.resolve("gokt.yaml"), yaml)
        Files.createDirectories(root.resolve("src/main/kotlin"))
        Files.writeString(root.resolve("src/main/kotlin/Main.kt"), "import core.greeting\n\nfun main() {\n    println(greeting(\"shop\"))\n}\n")

        ok(root, "add", "lib", "core")
        assertEquals(settings + "\n${SETTINGS_INTRO}\n${BEGIN}\ninclude(\"core\")\n${END}\n", read(root.resolve("settings.gradle.kts")))
        assertEquals(read(repo.resolve("launcher/src/main/resources/init/templates/build.gradle.kts.local.tmpl")).replace("@@REPO@@", repo.toString()), read(root.resolve("core/build.gradle.kts")))
        assertTrue(ok(root, "add", "dep", ".", "core").contains("- path: ./core"))
        assertEquals("# the shop's settings\nsource: src/main/kotlin # sources\n\ndependencies:   # libraries\n  # nothing yet\n  - path: ./core\n\nbind:\n  transitive: true # keep\n", read(root.resolve("gokt.yaml")))
        assertTrue(ok(root, "run").contains("hello, shop"))
    }

    @Test
    fun `a published build, the project applies the plugin without a version and gets repositories unless the settings declare them`(@TempDir tmp: Path) {
        ok(tmp, "init", "ws", "--workspace", "--module", "example.com/ws", "--gokt-version", "0.9.1", "--maven-local")
        val ws = tmp.resolve("ws")
        assertTrue(read(ws.resolve("build.gradle.kts")).contains("version \"v0.9.1\" apply false"))
        assertTrue(read(ws.resolve("settings.gradle.kts")).contains("dependencyResolutionManagement") && read(ws.resolve("settings.gradle.kts")).contains("        mavenLocal()\n"))
        ok(ws, "add", "app", "web")
        assertEquals("// a gokotlin project of this Gradle build (gokt add wrote this file; it is yours to edit)\nplugins {\n    id(\"io.github.caspianvahagn.gokotlin\")\n}\n", read(ws.resolve("web/build.gradle.kts")))
        assertEquals("module example.com/ws/web\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.9.1\n", read(ws.resolve("web/go.mod")))

        ok(tmp, "init", "single", "--module", "example.com/single", "--gokt-version", "0.9.1", "--maven-local")
        val single = tmp.resolve("single")
        ok(single, "add", "lib", "util")
        val build = read(single.resolve("util/build.gradle.kts"))
        assertTrue(build.contains("id(\"io.github.caspianvahagn.gokotlin\")\n}") && build.contains("repositories {\n    mavenLocal()\n    mavenCentral()\n"), build)

        // a root without the plugin: the project names the version itself, and the output says where it belongs
        val bare = Files.createDirectories(tmp.resolve("bare"))
        Files.writeString(bare.resolve("settings.gradle.kts"), "rootProject.name = \"bare\"\n")
        val out = ok(bare, "add", "lib", "util")
        assertTrue(out.contains("apply false"), out)
        assertTrue(read(bare.resolve("util/build.gradle.kts")).contains("id(\"io.github.caspianvahagn.gokotlin\") version \"${BuildInfo.version}\""))
        assertEquals(listOf("use ./util"), read(bare.resolve("go.work")).lines().filter { it.startsWith("use ") })

        // go.work gets the go line of the root module when that is newer than 1.26
        val newer = Files.createDirectories(tmp.resolve("newer"))
        Files.writeString(newer.resolve("settings.gradle.kts"), "rootProject.name = \"newer\"\n")
        Files.writeString(newer.resolve("go.mod"), "module example.com/newer\n\ngo 1.30.1\n")
        ok(newer, "add", "lib", "util")
        assertEquals(listOf("go 1.30.1", "use .", "use ./util"), read(newer.resolve("go.work")).lines().filter { it.startsWith("use ") || it.startsWith("go ") })
    }

    @Test
    fun `go work lists the newest go line of its modules, so the Go tools accept the workspace (P-186, GK-049)`(@TempDir tmp: Path) {
        ok(tmp, "init", "app0", "--module", "example.com/app0", "--local-rt", repo.resolve("rt").toString())
        val root = tmp.resolve("app0")
        // go get / go mod tidy of a newer Go writes the patch: go 1.26.0 is newer than go 1.26
        Files.writeString(root.resolve("go.mod"), read(root.resolve("go.mod")).replace("\ngo 1.26\n", "\ngo 1.26.0\n"))
        ok(root, "add", "lib", "core")
        assertTrue(read(root.resolve("go.work")).startsWith("go 1.26.0\n"), read(root.resolve("go.work")))
        // the Go tools inside the new module, with the workspace on (GOWORK unset): go build ./... works
        ok(root.resolve("core"), "build")
        val goEnv = System.getenv().filterKeys { it != "GOWORK" && it != "GOFLAGS" } + mapOf("GOPROXY" to "off")
        val go = ProcessBuilder("go", "build", "./...").directory(root.resolve("core").toFile()).redirectErrorStream(true).also { it.environment().clear(); it.environment().putAll(goEnv) }.start()
        val goOut = go.inputStream.bufferedReader().readText()
        assertEquals(0, go.waitFor(), goOut)

        // a module whose go line is newer later raises the line when the next project is added; a second add leaves it
        Files.writeString(root.resolve("core/go.mod"), read(root.resolve("core/go.mod")).replace("\ngo 1.26\n", "\ngo 1.26.3\n"))
        val out = ok(root, "add", "app", "app1")
        assertTrue(out.contains("gokt: go.work: use ./app1, go 1.26.3 (the newest go line of its modules; it was 1.26.0)\n"), out)
        assertEquals(listOf("go 1.26.3", "use .", "use ./core", "use ./app1"), read(root.resolve("go.work")).lines().filter { it.startsWith("go ") || it.startsWith("use ") })
        assertTrue(ok(root, "add", "lib", "util").contains("gokt: go.work: use ./util\n"))
        assertTrue(read(root.resolve("go.work")).startsWith("go 1.26.3\n"))
        // a refused edit (broken markers) writes nothing, also not the go line that is due
        Files.writeString(root.resolve("util/go.mod"), read(root.resolve("util/go.mod")).replace("\ngo 1.26\n", "\ngo 1.26.4\n"))
        Files.writeString(root.resolve("go.work"), read(root.resolve("go.work")) + END + "\n")
        val before = snapshot(root)
        assertEquals(1, gokt(root, "add", "lib", "more").first)
        assertEquals(before, snapshot(root))
    }

    @Test
    fun `outside a Gradle build, in a Groovy build and in a nested build that is not included, nothing is written`(@TempDir tmp: Path) {
        val nowhere = Files.createDirectories(tmp.resolve("nowhere"))
        val (code, _, err) = gokt(nowhere, "add", "lib", "core")
        assertEquals(1, code); assertTrue(err.contains("no settings.gradle.kts"), err)
        val groovy = Files.createDirectories(tmp.resolve("groovy"))
        Files.writeString(groovy.resolve("settings.gradle"), "rootProject.name = 'g'\n")
        assertTrue(gokt(groovy, "add", "lib", "core").third.contains("Groovy"))
        val outer = Files.createDirectories(tmp.resolve("outer"))
        Files.writeString(outer.resolve("settings.gradle.kts"), "rootProject.name = \"outer\"\n")
        val inner = Files.createDirectories(outer.resolve("tools/inner"))
        Files.writeString(inner.resolve("go.mod"), "module x\n")
        val nested = gokt(inner, "add", "lib", "core")
        assertEquals(1, nested.first); assertTrue(nested.third.contains("is not a project of the Gradle build"), nested.third)
        assertEquals(listOf("nowhere", "groovy", "outer").sorted(), Files.list(tmp).use { s -> s.map { it.fileName.toString() }.sorted().toList() })
        assertEquals("rootProject.name = \"outer\"\n", read(outer.resolve("settings.gradle.kts")))
        assertFalse(Files.exists(outer.resolve("core")) || Files.exists(outer.resolve("go.work")))
    }
}
