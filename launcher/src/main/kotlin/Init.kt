import go.embed.FS
import go.io.fs.FileMode
import go.os.chmod
import go.os.create
import go.os.readDirResult
import go.os.writeFile
import go.path.filepath.abs
import go.path.filepath.base
import go.path.filepath.clean
import go.path.filepath.dir
import go.path.filepath.join
import gokotlin.GoEmbed
import gokotlin.embedded

/** `gokt init` arguments (a port of cli/.../Init.kt: the same files, the same texts). */
class InitOptions(
    val dir: String,
    /** Go module path; null derives `example.com/<directory name>`. */
    val module: String?,
    /** Project name (Gradle root project, README); null: the directory name. */
    val name: String?,
    val force: Boolean,
    /** A local `rt` checkout (`<repo>/rt`): the scaffold then depends on the checkout. Null: published artifacts. */
    val localRt: String?,
    /** The gokotlin release the scaffold uses (`vX.Y.Z`); null: the version of this `gokt`. */
    val version: String?,
    /** Also resolve from `mavenLocal()` (a release dry run, docs/release.md). */
    val mavenLocal: Boolean,
)

/** The files of `gokt init` (src/main/resources/init, copied from cli/src/main/resources/init and the Gradle wrapper by scripts/launcher-gen.go). */
@GoEmbed("init")
val initFiles: FS = embedded()

/** The bytes of an embedded file of the scaffold, by path below the scaffold. */
private fun resource(path: String): List<Byte> = initFiles.readFile("init/$path")

private fun template(name: String, vars: List<Pair<String, String>>): String {
    var text = resource("templates/$name").toByteArray().decodeToString()
    for ((k, v) in vars) text = text.replace("@@$k@@", v)
    return text
}

private fun isControl(c: Char): Boolean = c.code < 32 || (c.code in 127..159)

/** `init [dir] [--module p] [--name n] [--force] [--local-rt d] [--gokt-version v] [--maven-local]`; null with a message on stderr for a bad command line. */
fun parseInit(args: List<String>): InitOptions? {
    var dir: String? = null
    var module: String? = null
    var name: String? = null
    var force = false
    var localRt: String? = null
    var version: String? = null
    var mavenLocal = false
    var i = 0
    while (i < args.size) {
        val a = args[i]
        if (a == "--module" || a == "--name" || a == "--local-rt" || a == "--gokt-version") {
            i++
            val v = args.getOrNull(i)
            if (v == null || v.startsWith("--")) {
                note("$a needs a value")
                return null
            }
            if (a == "--module") module = v
            if (a == "--name") name = v
            if (a == "--local-rt") localRt = v
            if (a == "--gokt-version") version = normalizeVersion(v)
        } else if (a == "--force") {
            force = true
        } else if (a == "--maven-local") {
            mavenLocal = true
        } else if (a.startsWith("--")) {
            note("unknown option '$a' for init")
            return null
        } else if (dir != null) {
            note("init takes one directory, got '$dir' and '$a'")
            return null
        } else {
            dir = a
        }
        i++
    }
    return InitOptions(dir ?: "", module, name, force, localRt, version, mavenLocal)
}

/** Derives `example.com/<directory name>` the way the JVM CLI does. */
private fun deriveModule(dirName: String): String {
    val sb = StringBuilder()
    for (c in dirName.lowercase()) sb.append(if (c.isLetterOrDigit() || c == '-' || c == '_' || c == '.') c else '-')
    val s = sb.toString().trim('-', '.')
    return "example.com/" + if (s.isEmpty()) "app" else s
}

/** `gokt init`: writes a minimal project that builds, runs and opens in IntelliJ (S8-07). Returns the exit code. */
fun runInit(o: InitOptions): Int {
    val target = clean(abs(o.dir))
    val existing = readDirResult(target).getOrNull()
    if (exists(target) && !isDirectory(target)) {
        note("$target is not a directory")
        return 1
    }
    if (existing != null && existing.isNotEmpty() && !o.force) {
        note("$target is not empty: gokt init needs an empty directory (or --force to overwrite the files it writes)")
        return 1
    }
    val baseName = base(target)
    val dirName = if (baseName == "/" || baseName == "." || baseName.isEmpty() || baseName == "\\") "app" else baseName
    val name = o.name ?: dirName
    if (name.any { it == '"' || it == '\\' || it == '$' || isControl(it) }) {
        note("the project name '$name' must not contain quotes, backslashes, '$' or control characters")
        return 2
    }
    val module = o.module ?: deriveModule(dirName)
    if (module.isBlank() || module.any { it.isWhitespace() || it == '"' }) {
        note("'$module' is not a Go module path")
        return 2
    }
    if (o.module == null) println("gokt: no --module given: using $module (derived from the directory name); edit go.mod to change it")
    val version = o.version ?: GOKT_VERSION

    val files = mutableListOf<Pair<String, List<Byte>>>() // path below target -> content; written in this order
    fun text(path: String, content: String) {
        files.add(Pair(path, content.encodeToByteArray().asList()))
    }
    val vars = mutableListOf("NAME" to name, "MODULE" to module, "VERSION" to version, "RT_VERSION" to version)
    fun set(key: String, value: String) {
        val at = vars.indexOfFirst { it.first == key }
        if (at >= 0) vars[at] = Pair(key, value) else vars.add(Pair(key, value))
    }
    val mavenLocalPlugin = if (o.mavenLocal) "        mavenLocal()\n" else ""
    val mavenLocalProject = if (o.mavenLocal) "    mavenLocal()\n" else ""
    val localRt = o.localRt
    if (localRt != null) {
        val rt = clean(abs(localRt))
        val repo = dir(rt)
        if (!isFile(join(rt, "go.mod")) || !isDirectory(join(repo, "gradle-plugin"))) {
            note("--local-rt must be the rt/ directory of a gokotlin checkout (rt/go.mod and ../gradle-plugin expected): $rt")
            return 2
        }
        set("REPO", repo)
        set("RT_VERSION", "v0.0.0")
        set("RT_REPLACE", "\nreplace github.com/CaspianVahagn/gokotlin/rt => $rt")
        set("SETUP", "\nThis project depends on the gokotlin checkout $repo (go.mod `replace`, the Gradle plugin as an included build, the compiler from\n`$repo/cli/build/install/gokt`: run `./gradlew :cli:installDist` there first). It is not portable; published artifacts replace this (docs/release.md).\n")
        text("settings.gradle.kts", template("settings.gradle.kts.local.tmpl", vars))
        text("build.gradle.kts", template("build.gradle.kts.local.tmpl", vars))
    } else {
        set("RT_REPLACE", "")
        set("SETUP", "")
        text("settings.gradle.kts", template("settings.gradle.kts.published.tmpl", vars + listOf("MAVEN_LOCAL" to mavenLocalPlugin)))
        text("build.gradle.kts", template("build.gradle.kts.published.tmpl", vars + listOf("MAVEN_LOCAL" to mavenLocalProject)))
    }
    text("go.mod", template("go.mod.tmpl", vars).replace("\n\n\n", "\n\n").trimEnd() + "\n")
    text("gokt.yaml", template("gokt.yaml.tmpl", vars))
    text("src/main/kotlin/Main.kt", template("Main.kt.tmpl", vars))
    text("src/test/kotlin/MainTest.kt", template("MainTest.kt.tmpl", vars))
    text(".gitignore", template("gitignore.tmpl", vars))
    text("gradle.properties", template("gradle.properties.tmpl", vars))
    text("README.md", template("README.md.tmpl", vars))
    text(".run/goktRun.run.xml", template("run-goktRun.xml.tmpl", vars))
    text(".run/goktDebug.run.xml", template("run-goktDebug.xml.tmpl", vars))
    for (f in listOf("gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties", "gradlew", "gradlew.bat")) files.add(Pair(f, resource(f)))

    for ((path, bytes) in files) {
        val file = join(target, path)
        ensureDir(parentOf(file))
        if (path == "gradlew") {
            writeFile(file, bytes, FileMode(493)) // 0755; the umask would take bits off, so the mode is set again below
            chmod(file, FileMode(493))
        } else {
            val out = create(file)!!
            try {
                out.write(bytes)
            } finally {
                out.close()
            }
        }
    }
    println("gokt: created ${files.size} files in $target")
    if (localRt != null) {
        println("gokt: LOCAL SETUP: this project depends on the gokotlin checkout ${dir(clean(abs(localRt)))}; run `./gradlew :cli:installDist` there first")
    } else {
        println("gokt: published setup: gokotlin $version from https://jitpack.io (Go module github.com/CaspianVahagn/gokotlin/rt $version)")
    }
    println("gokt: next: cd $target && gokt run   (needs Go 1.26 on PATH; with Gradle instead: ./gradlew goktRun, needs JDK 25)")
    return 0
}
