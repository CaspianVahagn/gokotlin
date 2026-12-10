package gokotlin.cli

import gokotlin.driver.ProjectConfig
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties

/** `gokt init` arguments (S8-07). */
class InitOptions(
    val dir: Path,
    /** Go module path; null derives `example.com/<directory name>`. */
    val module: String? = null,
    /** Project name (Gradle root project, README); null: the directory name. */
    val name: String? = null,
    val force: Boolean = false,
    /** A local `rt` checkout (`<repo>/rt`): the scaffold then depends on the checkout (go.mod `replace`, the Gradle plugin as an included build). Null: published artifacts. */
    val localRt: Path? = null,
    /** The gokotlin release the scaffold uses (`vX.Y.Z`); null: the version of this `gokt`. */
    val version: String? = null,
    /** Also resolve from `mavenLocal()` (a release dry run, docs/release.md). */
    val mavenLocal: Boolean = false,
    /** The root of a Gradle build for several gokotlin projects (P-169): no `go.mod`, no sources; [module] is the prefix of the projects' module paths. */
    val workspace: Boolean = false,
)

/**
 * `gokt init [dir] [--module <path>] [--name <app>] [--force] [--local-rt <repo>/rt]` (S8-07): writes a minimal project that builds, runs and opens in IntelliJ.
 * With `--workspace` (P-169) it writes the root of a Gradle build for several gokotlin projects instead (no `go.mod`, no sources): `gokt add` ([Add]) adds the projects.
 * Templates are the `.tmpl` resources below `init/templates/` with `@@KEY@@` placeholders; the output depends only on the arguments and the versions of this build (deterministic).
 */
object Init {
    private val buildProps: Properties by lazy {
        Properties().also { p -> Init::class.java.getResourceAsStream("/gokt-build.properties")?.use(p::load) ?: error("gokt-build.properties is missing from this gokt") }
    }

    /** The release version of this `gokt` (`vX.Y.Z`). */
    val goktVersion: String get() = buildProps.getProperty("version")

    private fun resource(path: String): ByteArray = (Init::class.java.getResourceAsStream("/init/$path") ?: throw ProjectException("gokt init: resource init/$path is missing from this gokt")).use { it.readBytes() }
    internal fun template(name: String, vars: Map<String, String>): String =
        vars.entries.fold(String(resource("templates/$name"), Charsets.UTF_8)) { text, (k, v) -> text.replace("@@$k@@", v) }

    /** Returns the exit code; messages go to [out], problems to [err]. */
    fun run(o: InitOptions, out: PrintStream = System.out, err: PrintStream = System.err): Int {
        val dir = o.dir.toAbsolutePath().normalize()
        if (Files.exists(dir) && !Files.isDirectory(dir)) { err.println("gokt: $dir is not a directory"); return 1 }
        if (Files.isDirectory(dir) && !o.force && Files.list(dir).use { it.findAny().isPresent }) {
            err.println("gokt: $dir is not empty: gokt init needs an empty directory (or --force to overwrite the files it writes)"); return 1
        }
        val dirName = dir.fileName?.toString().orEmpty().ifEmpty { "app" }
        val name = o.name ?: dirName
        if (name.any { it == '"' || it == '\\' || it == '$' || it.isISOControl() }) { err.println("gokt: the project name '$name' must not contain quotes, backslashes, '$' or control characters"); return 2 }
        val module = o.module ?: ("example.com/" + deriveModulePart(dirName))
        if (module.isBlank() || module.any { it.isWhitespace() || it == '"' }) { err.println("gokt: '$module' is not a Go module path"); return 2 }
        if (o.module == null) {
            if (o.workspace) out.println("gokt: no --module given: using $module as the prefix of the projects' module paths ($module/<name>); edit gokt.modulePrefix in gradle.properties to change it")
            else out.println("gokt: no --module given: using $module (derived from the directory name); edit go.mod to change it")
        }
        val version = o.version ?: goktVersion

        val files = LinkedHashMap<String, ByteArray>() // path below dir -> content; written in this order
        fun text(path: String, content: String) { files[path] = content.toByteArray(Charsets.UTF_8) }
        val vars = mutableMapOf("NAME" to name, "MODULE" to module, "VERSION" to version, "RT_VERSION" to version, "RUN" to "", "TASK" to "")
        val setup = if (o.localRt != null) "local" else "published"
        if (o.localRt != null) {
            val rt = o.localRt.toAbsolutePath().normalize()
            val repo = rt.parent
            if (!Files.isRegularFile(rt.resolve("go.mod")) || repo == null || !Files.isDirectory(repo.resolve("gradle-plugin"))) {
                err.println("gokt: --local-rt must be the rt/ directory of a gokotlin checkout (rt/go.mod and ../gradle-plugin expected): $rt"); return 2
            }
            vars["REPO"] = repo.toString(); vars["RT_VERSION"] = "v0.0.0"
            vars["RT_REPLACE"] = "\nreplace github.com/CaspianVahagn/gokotlin/rt => $rt"
            vars["SETUP"] = "\nThis project depends on the gokotlin checkout $repo (go.mod `replace`, the Gradle plugin as an included build, the compiler from\n`$repo/cli/build/install/gokt`: run `./gradlew :cli:installDist` there first). It is not portable; published artifacts replace this (docs/release.md).\n"
        } else {
            vars["RT_REPLACE"] = ""; vars["SETUP"] = ""
        }
        val mavenLocalPlugin = if (o.mavenLocal) "        mavenLocal()\n" else ""
        val mavenLocalProject = if (o.mavenLocal) "    mavenLocal()\n" else ""
        if (o.workspace) {
            // P-169: the root of a build for several projects; `gokt add` writes the projects and the lines between the markers
            text("settings.gradle.kts", template("settings.gradle.kts.$setup.tmpl", vars + ("MAVEN_LOCAL" to mavenLocalPlugin)) + template("settings.gradle.kts.workspace.$setup.tmpl", vars + ("MAVEN_LOCAL" to mavenLocalPlugin)))
            text("build.gradle.kts", template("build.gradle.kts.workspace.$setup.tmpl", vars))
            text("go.work", BuildFiles.newGoWork(template("go.work.tmpl", vars), "1.26", emptyList()))
            text(".gitignore", template("gitignore.tmpl", vars))
            text("gradle.properties", template("gradle.properties.tmpl", vars) + template("gradle.properties.workspace.tmpl", vars))
            text("README.md", template("README.workspace.md.tmpl", vars))
        } else {
            text("settings.gradle.kts", template("settings.gradle.kts.$setup.tmpl", vars + ("MAVEN_LOCAL" to mavenLocalPlugin)))
            text("build.gradle.kts", template("build.gradle.kts.$setup.tmpl", vars + ("MAVEN_LOCAL" to mavenLocalProject)))
            text("go.mod", template("go.mod.tmpl", vars).replace("\n\n\n", "\n\n").trimEnd() + "\n")
            text(ProjectConfig.FILE, template("gokt.yaml.tmpl", vars))
            text("src/main/kotlin/Main.kt", template("Main.kt.tmpl", vars))
            text("src/test/kotlin/MainTest.kt", template("MainTest.kt.tmpl", vars))
            text(".gitignore", template("gitignore.tmpl", vars))
            text("gradle.properties", template("gradle.properties.tmpl", vars))
            text("README.md", template("README.md.tmpl", vars))
            text(".run/goktRun.run.xml", template("run-goktRun.xml.tmpl", vars))
            text(".run/goktDebug.run.xml", template("run-goktDebug.xml.tmpl", vars))
        }
        for (f in listOf("gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties", "gradlew", "gradlew.bat")) files[f] = resource(f)

        for ((path, bytes) in files) {
            val target = dir.resolve(path)
            Files.createDirectories(target.parent)
            Files.write(target, bytes)
        }
        runCatching { Files.setPosixFilePermissions(dir.resolve("gradlew"), PosixFilePermissions.fromString("rwxr-xr-x")) }
        out.println("gokt: created ${files.size} files in $dir")
        if (o.localRt != null) {
            out.println("gokt: LOCAL SETUP: this project depends on the gokotlin checkout ${o.localRt.toAbsolutePath().normalize().parent}; run `./gradlew :cli:installDist` there first")
        } else {
            out.println("gokt: published setup: gokotlin $version from https://jitpack.io (Go module github.com/CaspianVahagn/gokotlin/rt $version)")
        }
        if (o.workspace) out.println("gokt: next: cd $dir && gokt add app <name>   (gokt add lib <name> for a library, --uses <lib> to depend on it; then ./gradlew :<name>:goktRun, or gokt run in <name>/)")
        else out.println("gokt: next: cd $dir && gokt run   (needs Go 1.26 on PATH; with Gradle instead: ./gradlew goktRun, needs JDK 25)")
        return 0
    }

    /** The last part of a derived module path: [dirName] in lower case, other characters than letters, digits, `-`, `_`, `.` as `-`; `app` when nothing is left. */
    fun deriveModulePart(dirName: String): String =
        dirName.lowercase().map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.') it else '-' }.joinToString("").trim('-', '.').ifEmpty { "app" }

    /** Parses `init [dir] [--module p] [--name n] [--force] [--local-rt d] [--gokt-version v] [--maven-local]`; null with a message on [err] for a bad command line. */
    fun parse(args: List<String>, err: PrintStream = System.err): InitOptions? {
        var dir: Path? = null; var module: String? = null; var name: String? = null; var force = false; var localRt: Path? = null; var version: String? = null; var mavenLocal = false; var workspace = false
        var i = 0
        fun value(flag: String): String? = args.getOrNull(++i).also { if (it == null || it.startsWith("--")) { err.println("gokt: $flag needs a value"); return null } }
        while (i < args.size) {
            when (val a = args[i]) {
                "--module" -> module = value(a) ?: return null
                "--name" -> name = value(a) ?: return null
                "--local-rt" -> localRt = Path.of(value(a) ?: return null)
                "--gokt-version" -> version = (value(a) ?: return null).let { if (it.startsWith("v")) it else "v$it" }
                "--force" -> force = true
                "--maven-local" -> mavenLocal = true
                "--workspace" -> workspace = true
                else -> if (a.startsWith("--")) { err.println("gokt: unknown option '$a' for init"); return null } else if (dir != null) { err.println("gokt: init takes one directory, got '$dir' and '$a'"); return null } else dir = Path.of(a)
            }
            i++
        }
        return InitOptions(dir ?: Path.of(""), module, name, force, localRt, version, mavenLocal, workspace)
    }
}
