import go.io.fs.FileMode
import go.os.chmod
import go.path.filepath.join
import go.strings.Builder
import go.strings.newReader
import gokotlin.tui.Stream
import gokotlin.tui.Tui
import gokotlin.tui.UiFlags
import gokotlin.tui.uiMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** P-102c: every readiness check on fixture projects in temporary directories (no network, no Go, no JDK started), the fixes, and the version helpers. */
class ReadinessTest : TempDirTest() {
    private val v = "v1.2.3"
    private val good = ReadinessEnv("go1.26.2", 25, v)

    /** A scaffold of `gokt init` for version v1.2.3 (every file the checks look at). */
    private fun project(): String {
        val dir = join(tempDir(), "demo")
        assertEquals(0, runInit(InitOptions(dir, "example.com/demo", null, false, null, v, false)))
        return dir
    }

    private fun find(findings: List<Finding>, what: String): Finding = findings.first { it.what == what }

    private fun levels(findings: List<Finding>, what: String): List<Level> = findings.filter { it.what == what }.map { it.level }

    /** Writes the stub files that cover the imports of the scaffold (`go.strings.toUpper`). */
    private fun writeStubs(dir: String, vararg packages: String) {
        for (p in packages) writeText(join(dir, "build", "gokt", "bindings", "go", p), "package x\n")
    }

    @Test
    fun `a fresh scaffold has no error and no warning but the missing stubs`() {
        val dir = project()
        val findings = checkProject(dir, good)
        assertEquals(emptyList(), findings.filter { it.level == Level.ERROR }.map { it.what })
        assertEquals(listOf("stubs"), findings.filter { it.level == Level.WARN }.map { it.what })
        writeStubs(dir, "strings.kt")
        val after = checkProject(dir, good)
        assertFalse(hasProblems(after), after.map { it.what + ": " + it.message }.toString())
        assertEquals(Level.OK, find(after, "rt").level)
        assertEquals(Level.OK, find(after, "gradle").level)
        assertEquals(Level.OK, find(after, "gradle.properties").level)
        assertEquals(Level.OK, find(after, "plugin").level)
        assertEquals(Level.INFO, find(after, "mise").level)
        assertEquals(emptyList(), readinessSummary(after))
    }

    @Test
    fun `a missing Gradle wrapper is a warning without a fix`() {
        val dir = project()
        writeStubs(dir, "strings.kt")
        go.os.remove(join(dir, "gradlew"))
        val f = find(checkProject(dir, good), "gradle")
        assertEquals(Level.WARN, f.level)
        assertTrue(f.message.contains("no Gradle wrapper"), f.message)
        assertNull(f.fix)
        // the stubs fix goes through the compiler then, not through Gradle
        go.os.remove(join(dir, "build", "gokt", "bindings", "go", "strings.kt"))
        assertEquals("gokt", find(checkProject(dir, good), "stubs").fix!!.arg)
    }

    @Test
    fun `a gradlew that is not executable is an error that chmod fixes`() {
        val dir = project()
        chmod(join(dir, "gradlew"), FileMode("644".toInt(8)))
        val f = find(checkProject(dir, good), "gradle")
        assertEquals(Level.ERROR, f.level)
        val fix = f.fix!!
        assertNull(applyFix(dir, fix) { _, _, _ -> 0 })
        assertEquals(Level.OK, find(checkProject(dir, good), "gradle").level)
    }

    @Test
    fun `the wrapper version must be one the Kotlin Gradle plugin supports`() {
        val dir = project()
        val file = join(dir, "gradle", "wrapper", "gradle-wrapper.properties")
        writeText(file, "distributionUrl=https\\://services.gradle.org/distributions/gradle-7.6-bin.zip\n")
        assertEquals(Level.WARN, find(checkProject(dir, good), "gradle").level)
        writeText(file, "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.13-bin.zip\n")
        assertEquals(Level.WARN, find(checkProject(dir, good), "gradle").level)
        writeText(file, "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.14-bin.zip\n")
        assertEquals(Level.OK, find(checkProject(dir, good), "gradle").level)
        writeText(file, "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.5.0-bin.zip\n")
        assertEquals(Level.OK, find(checkProject(dir, good), "gradle").level)
        writeText(file, "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.8.1-bin.zip\n")
        assertEquals(Level.OK, find(checkProject(dir, good), "gradle").level)
        writeText(file, "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.9.0-bin.zip\n")
        assertEquals(Level.WARN, find(checkProject(dir, good), "gradle").level)
        assertEquals("9.9.0", wrapperVersion(dir))
    }

    @Test
    fun `an old plugin version is a warning that rewrites the version line, and the rt requirement follows the plugin`() {
        val dir = project()
        writeStubs(dir, "strings.kt")
        val file = join(dir, "build.gradle.kts")
        writeText(file, readText(file).replace("version \"v1.2.3\"", "version \"v1.0.0\""))
        var findings = checkProject(dir, good)
        val plugin = find(findings, "plugin")
        assertEquals(Level.WARN, plugin.level)
        assertTrue(plugin.message.contains("1.0.0") && plugin.message.contains(v), plugin.message)
        // go.mod requires v1.2.3 but the project is on v1.0.0: the rt check follows the plugin, so rt differs too
        assertEquals(Level.WARN, find(findings, "rt").level)
        assertNull(applyFix(dir, plugin.fix!!) { _, _, _ -> 0 })
        assertTrue(readText(file).contains("version \"v1.2.3\""), readText(file))
        findings = checkProject(dir, good)
        assertEquals(listOf(Level.OK), levels(findings, "plugin"))
        assertEquals(listOf(Level.OK), levels(findings, "rt"))
    }

    @Test
    fun `a plugin newer than this gokt is a warning without a fix`() {
        val dir = project()
        val file = join(dir, "build.gradle.kts")
        writeText(file, readText(file).replace("version \"v1.2.3\"", "version \"v1.3.0\""))
        val plugin = find(checkProject(dir, good), "plugin")
        assertEquals(Level.WARN, plugin.level)
        assertNull(plugin.fix)
    }

    @Test
    fun `an rt requirement that differs from the plugin is a warning, go get is the fix`() {
        val dir = project()
        writeStubs(dir, "strings.kt")
        writeText(join(dir, "go.mod"), "module example.com/demo\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.1.0\n")
        val rt = find(checkProject(dir, good), "rt")
        assertEquals(Level.WARN, rt.level)
        assertTrue(rt.message.contains("v1.1.0") && rt.message.contains(v.removePrefix("v")), rt.message)
        val ran = ArrayList<String>()
        assertNull(applyFix(dir, rt.fix!!) { name, args, where ->
            ran.add("$name ${args.joinToString(" ")} in $where")
            0
        })
        assertEquals(listOf("go get github.com/CaspianVahagn/gokotlin/rt@v1.2.3 in $dir"), ran)
        // a failing go get is reported, not hidden
        assertEquals("go get github.com/CaspianVahagn/gokotlin/rt@v1.2.3 failed (exit 1)", applyFix(dir, rt.fix) { _, _, _ -> 1 })
    }

    @Test
    fun `a replace of rt with a checkout is fine whatever its version`() {
        val dir = project()
        writeText(join(dir, "go.mod"), "module example.com/demo\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => /src/gokotlin/rt\n")
        assertEquals(Level.OK, find(checkProject(dir, good), "rt").level)
        writeText(join(dir, "go.mod"), "module example.com/demo\n\ngo 1.26\n")
        assertEquals(Level.WARN, find(checkProject(dir, good), "rt").level)
        assertEquals(RtRequire("v1.0.0", false).version, readRtRequire("module m\nrequire (\n\tgithub.com/CaspianVahagn/gokotlin/rt v1.0.0 // pinned\n)\n").version)
    }

    @Test
    fun `gradle_properties without the configuration cache is a warning that the fix repairs`() {
        val dir = project()
        val props = join(dir, "gradle.properties")
        writeText(props, "org.gradle.jvmargs=-Xmx2g\norg.gradle.configuration-cache=false\n")
        val f = find(checkProject(dir, good), "gradle.properties")
        assertEquals(Level.WARN, f.level)
        assertNull(applyFix(dir, f.fix!!) { _, _, _ -> 0 })
        assertEquals("org.gradle.jvmargs=-Xmx2g\norg.gradle.configuration-cache=true\n", readText(props))
        go.os.remove(props)
        assertNull(applyFix(dir, find(checkProject(dir, good), "gradle.properties").fix!!) { _, _, _ -> 0 })
        assertEquals("org.gradle.configuration-cache=true\n", readText(props))
        assertEquals(Level.OK, find(checkProject(dir, good), "gradle.properties").level)
    }

    @Test
    fun `mise pins that differ from what is found are warnings, matching ones are fine`() {
        val dir = project()
        writeStubs(dir, "strings.kt")
        writeText(join(dir, "mise.toml"), "[tools]\njava = \"temurin-21\"\ngradle = \"8.5\"\ngo = \"1.24\"\n")
        val findings = checkProject(dir, good)
        assertEquals(Level.WARN, find(findings, "mise java").level)
        assertTrue(find(findings, "mise java").message.contains("needs JDK 25"), find(findings, "mise java").message)
        assertEquals(Level.WARN, find(findings, "mise gradle").level)
        assertEquals(Level.WARN, find(findings, "mise go").level)
        assertTrue(find(findings, "mise go").message.contains("go1.26.2"), find(findings, "mise go").message)
        // the pins of the project itself: all fine
        writeText(join(dir, "mise.toml"), "[tools]\njava = \"temurin-25\"\ngradle = \"9.5.0\"\ngo = \"1.26\"\n")
        writeText(join(dir, "gradle", "wrapper", "gradle-wrapper.properties"), "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.5.0-bin.zip\n")
        val ok = checkProject(dir, good)
        assertEquals(listOf(Level.OK), levels(ok, "mise java"))
        assertEquals(listOf(Level.OK), levels(ok, "mise gradle"))
        assertEquals(listOf(Level.OK), levels(ok, "mise go"))
        // the JDK that gokt uses is another major version than the pin
        assertEquals(Level.WARN, find(checkProject(dir, ReadinessEnv("go1.26.2", 26, v)), "mise java").level)
        // .tool-versions is read as well
        go.os.remove(join(dir, "mise.toml"))
        writeText(join(dir, ".tool-versions"), "java temurin-25.0.1+9\ngo 1.26\n")
        assertEquals(mapOf("java" to "temurin-25.0.1+9", "go" to "1.26"), readToolPins(dir))
        assertEquals(Level.OK, find(checkProject(dir, good), "mise go").level)
    }

    @Test
    fun `stale stubs are named by the import that has none`() {
        val dir = project()
        val main = join(dir, "src", "main", "kotlin", "Main.kt")
        writeText(main, "import go.os.exec.command\nimport go.strings.toUpper as up\n\nfun main() {}\n")
        // no stubs at all
        val none = find(checkProject(dir, good), "stubs")
        assertEquals(Level.WARN, none.level)
        assertEquals("gradle", none.fix!!.arg)
        // stubs for one of the two packages: the other import is the stale one
        writeStubs(dir, "strings.kt")
        val stale = find(checkProject(dir, good), "stubs")
        assertEquals(Level.WARN, stale.level)
        assertTrue(stale.message.contains("go.os.exec.command"), stale.message)
        // every import covered: nested packages are directories
        writeStubs(dir, join("os", "exec.kt"))
        assertEquals(Level.OK, find(checkProject(dir, good), "stubs").level)
        assertEquals(listOf("go.os.exec", "go.strings"), stubbedPackages(join(dir, "build", "gokt", "bindings")))
        assertEquals(listOf("go.os.exec.command", "go.strings.toUpper"), goImports(join(dir, "src", "main", "kotlin")))
        // a module path with dots
        writeStubs(dir, join("example.com", "widgets.kt"))
        assertEquals(emptyList(), uncoveredImports(listOf("go.example.com.widgets.NewX"), stubbedPackages(join(dir, "build", "gokt", "bindings"))))
    }

    @Test
    fun `a dash in a module path is an underscore in the Kotlin package of the import (Q1045)`() {
        val dir = project()
        writeText(join(dir, "src", "main", "kotlin", "Main.kt"), "import go.github.com.golang_jwt.jwt.v5.*\n\nfun main() {}\n")
        writeStubs(dir, join("github.com", "golang-jwt", "jwt", "v5.kt"))
        assertEquals(listOf("go.github.com.golang_jwt.jwt.v5"), stubbedPackages(join(dir, "build", "gokt", "bindings")))
        val f = find(checkProject(dir, good), "stubs")
        assertEquals(Level.OK, f.level, f.message)
    }

    @Test
    fun `an import of a package as a qualifier is stale until the stubs were written for it (P-303)`() {
        val dir = project()
        val main = join(dir, "src", "main", "kotlin", "Main.kt")
        val bindings = join(dir, "build", "gokt", "bindings")
        writeText(main, "import go.crypto.sha256.sum256\nimport go.strings.*\n\nfun main() {}\n")
        writeStubs(dir, join("crypto", "sha256.kt"), "strings.kt")
        assertEquals(Level.OK, find(checkProject(dir, good), "stubs").level)
        // the package imported as a qualifier, in any form of the directive: the stubs of before have no qualifier for it
        writeText(main, "import go.crypto.`sha256` as sha\nimport go\n    .strings.*\n\nfun main() {}\n")
        assertEquals(listOf("go.crypto.sha256", "go.strings.*"), goImports(join(dir, "src", "main", "kotlin")))
        val stale = find(checkProject(dir, good), "stubs")
        assertEquals(Level.WARN, stale.level)
        assertTrue(stale.message.contains("go.crypto.sha256 (as a qualifier)"), stale.message)
        // written for it: the qualifier file is no package of its own
        writeStubs(dir, join("crypto", "sha256@qualifier.kt"))
        writeText(join(bindings, QUALIFIERS_FILE), "crypto/sha256\n")
        assertEquals(listOf("go.crypto.sha256"), requestedQualifiers(bindings))
        assertEquals(listOf("go.crypto.sha256", "go.strings"), stubbedPackages(bindings))
        assertEquals(Level.OK, find(checkProject(dir, good), "stubs").level)
        // a star import or a member import of the package is no qualifier import
        assertEquals(emptyList(), staleQualifierImports(listOf("go.strings.*", "go.crypto.sha256.sum256"), stubbedPackages(bindings), emptyList()))
    }

    @Test
    fun `go that is missing or too old is an error`() {
        val dir = project()
        assertEquals(Level.ERROR, find(checkProject(dir, ReadinessEnv(null, 25, v)), "go").level)
        assertEquals(Level.ERROR, find(checkProject(dir, ReadinessEnv("go1.24.0", 25, v)), "go").level)
        assertEquals(Level.OK, find(checkProject(dir, ReadinessEnv("go1.27.2", 25, v)), "go").level)
    }

    @Test
    fun `a project without a Gradle build is checked without Gradle findings being errors`() {
        val dir = tempDir()
        writeText(join(dir, "go.mod"), "module example.com/x\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.2.3\n")
        val findings = checkProject(dir, good)
        assertEquals(Level.INFO, find(findings, "plugin").level)
        assertEquals(Level.OK, find(findings, "rt").level)
        assertEquals(Level.INFO, find(findings, "gokt.yaml").level)
        assertEquals(emptyList(), findings.filter { it.level == Level.ERROR })
    }

    @Test
    fun `P-747 a gokt yaml that a build stops at is an error, not present`() {
        val dir = tempDir()
        writeText(join(dir, "go.mod"), "module example.com/x\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.2.3\n")
        writeText(join(dir, "gokt.yaml"), "source: src/main/kotlin\nbogus: 1\n")
        val findings = checkProject(dir, good)
        assertEquals(Level.ERROR, find(findings, "gokt.yaml").level)
        assertTrue(find(findings, "gokt.yaml").message.startsWith("gokt.yaml:2: unknown key 'bogus'"), find(findings, "gokt.yaml").message)
    }

    @Test
    fun `a gokt yaml only project has no warning: no Gradle wrapper and no stubs are information (P-266)`() {
        val dir = tempDir()
        writeText(join(dir, "go.mod"), "module example.com/x\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.2.3\n")
        writeText(join(dir, "gokt.yaml"), "source: src/main/kotlin\n")
        writeText(join(dir, "src", "main", "kotlin", "Main.kt"), "package demo\n\nimport go.strings\n\nfun main() = go.strings.toUpper(\"x\")\n")
        val findings = checkProject(dir, good)
        assertFalse(hasProblems(findings), findings.map { it.what + ": " + it.message }.toString())
        assertEquals(listOf(Level.INFO), levels(findings, "gradle"))
        assertEquals(listOf(Level.INFO), levels(findings, "stubs"))
        assertTrue(find(findings, "gradle").message.contains("no Gradle wrapper"), find(findings, "gradle").message)
        assertNull(find(findings, "stubs").fix)
        assertNull(readinessSummary(findings).firstOrNull())
    }

    @Test
    fun `missing stubs are a warning with the fix when an IDE project is there, information without a Gradle build or IDE project`() {
        val dir = tempDir()
        writeText(join(dir, "go.mod"), "module example.com/x\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.2.3\n")
        writeText(join(dir, "src", "main", "kotlin", "Main.kt"), "package demo\n\nimport go.strings\n\nfun main() = go.strings.toUpper(\"x\")\n")
        assertEquals(Level.INFO, find(checkProject(dir, good), "stubs").level)
        ensureDir(join(dir, ".idea"))
        val idea = find(checkProject(dir, good), "stubs")
        assertEquals(Level.WARN, idea.level)
        assertEquals("gokt", idea.fix!!.arg)
        go.os.remove(join(dir, ".idea"))
        writeText(join(dir, "build.gradle.kts"), "plugins {}\n")
        val gradle = find(checkProject(dir, good), "stubs")
        assertEquals(Level.WARN, gradle.level)
        assertTrue(gradle.fix != null)
    }

    @Test
    fun `a Gradle project without a wrapper is a warning, a project without a Gradle build is information`() {
        val plain = tempDir()
        writeText(join(plain, "go.mod"), "module example.com/x\n\ngo 1.26\n")
        assertEquals(Level.INFO, find(checkProject(plain, good), "gradle").level)
        val gradle = tempDir()
        writeText(join(gradle, "go.mod"), "module example.com/x\n\ngo 1.26\n")
        writeText(join(gradle, "build.gradle.kts"), "plugins {}\n")
        val f = find(checkProject(gradle, good), "gradle")
        assertEquals(Level.WARN, f.level)
        assertTrue(f.message.contains("no Gradle wrapper"), f.message)
    }

    @Test
    fun `versions compare by number, a pre-release is older than its release`() {
        assertTrue(compareVersions("v0.2.0-alpha.7", "v0.2.0") < 0)
        assertTrue(compareVersions("v0.2.0-alpha.7", "v0.2.0-alpha.10") < 0)
        assertTrue(compareVersions("v0.10.0", "v0.9.9") > 0)
        assertEquals(0, compareVersions("v1.2.3", "1.2.3"))
        assertEquals("25.0.1", versionNumbers("temurin-25.0.1+9"))
        assertEquals("1.26.2", versionNumbers("go1.26.2"))
        assertEquals(25, majorOf("temurin-25"))
    }

    @Test
    fun `the plugin line is rewritten in place with the version as given`() {
        val text = "plugins {\n    id(\"io.github.caspianvahagn.gokotlin\") version \"v0.1.0\"\n}\n"
        assertEquals("plugins {\n    id(\"io.github.caspianvahagn.gokotlin\") version \"v0.2.0\"\n}\n", withPluginVersion(text, "v0.2.0"))
        assertEquals("plugins {\n    id(\"io.github.caspianvahagn.gokotlin\") version \"0.2.0\"\n}\n", withPluginVersion(text.replace("v0.1.0", "0.1.0"), "0.2.0"))
        assertNull(withPluginVersion("plugins { }\n", "v0.2.0"))
    }

    private fun tui(yes: Boolean, input: String = ""): Pair<Tui, Builder> {
        val out = Builder()
        val tty = Stream(true)
        val u = uiMode(emptyMap(), tty, tty, UiFlags(plain = true, yes = yes))
        return Pair(Tui(u, emptyMap(), newReader(input), out), out)
    }

    @Test
    fun `fixes are applied under --fix and --yes and only after a yes otherwise, never silently without a person`() {
        val dir = project()
        writeStubs(dir, "strings.kt")
        writeText(join(dir, "go.mod"), "module example.com/demo\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.0.0\n")
        val ran = ArrayList<String>()
        val run = { name: String, args: List<String>, _: String ->
            ran.add("$name ${args.joinToString(" ")}")
            writeText(join(dir, "go.mod"), "module example.com/demo\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.2.3\n")
            0
        }
        val findings = checkProject(dir, good)
        assertTrue(hasProblems(findings))
        // plain, no terminal answers, no --fix: nothing changes
        val none = Tui(uiMode(emptyMap(), Stream(false), Stream(false), UiFlags()), emptyMap(), null, Builder())
        assertNull(offerFixes(dir, good, findings, false, none, run))
        assertEquals(emptyList(), ran)
        // --yes asks nothing and fixes
        val (yes, _) = tui(true)
        val after = offerFixes(dir, good, findings, false, yes, run)
        assertNotNull(after)
        assertEquals(listOf("go get github.com/CaspianVahagn/gokotlin/rt@v1.2.3"), ran)
        assertFalse(hasProblems(after!!))
    }

    @Test
    fun `--fix asks before each fix on a prompt and skips the ones that are refused`() {
        val dir = project()
        writeStubs(dir, "strings.kt")
        writeText(join(dir, "go.mod"), "module example.com/demo\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.0.0\n")
        val ran = ArrayList<String>()
        val run = { name: String, args: List<String>, _: String ->
            ran.add("$name")
            0
        }
        val (no, out) = tui(false, "n\n")
        assertNull(offerFixes(dir, good, checkProject(dir, good), true, no, run))
        assertEquals(emptyList(), ran)
        assertTrue(out.string().contains("Fix: go get"), out.string())
        val (answers, _) = tui(false, "y\n")
        offerFixes(dir, good, checkProject(dir, good), true, answers, run)
        assertEquals(listOf("go"), ran)
    }

    @Test
    fun `the short summary before build lists at most three problems and points to doctor`() {
        val findings = listOf(
            Finding(Level.OK, "go", "go1.26"),
            Finding(Level.WARN, "rt", "one"), Finding(Level.WARN, "plugin", "two"), Finding(Level.ERROR, "gradle", "three"), Finding(Level.WARN, "stubs", "four"),
        )
        val lines = readinessSummary(findings)
        assertEquals(listOf("warn rt: one", "warn plugin: two", "FAIL gradle: three", "... and 1 more", "gokt doctor shows them, gokt doctor --fix repairs what is safe"), lines)
    }
}
