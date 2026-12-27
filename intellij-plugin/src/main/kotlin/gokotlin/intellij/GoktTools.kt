package gokotlin.intellij

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Where [GoktTools] looks: everything it reads from the machine is passed in, so tests use temp dirs and maps (P-94). */
class ToolContext(
    /** the PATH value of the process (an IDE started from the desktop has no login-shell PATH) */
    val pathVar: String,
    val env: Map<String, String>,
    val home: Path,
    val windows: Boolean,
    /** where a system-wide Go lives, in order (absolute directories) */
    val systemGoDirs: List<String> = defaultSystemGoDirs(windows),
    /** `go env GOPATH` of the given go executable, null when it cannot be run */
    val goPathOf: (String) -> String? = GoktTools::goEnvGopath,
) {
    companion object {
        fun defaultSystemGoDirs(windows: Boolean): List<String> =
            if (windows) listOf("C:\\Program Files\\Go\\bin")
            else listOf("/usr/local/go/bin", "/usr/lib/go/bin", "/opt/homebrew/bin", "/usr/local/bin")

        fun system(): ToolContext {
            val windows = System.getProperty("os.name").lowercase().contains("win")
            val env = System.getenv()
            return ToolContext(env["PATH"] ?: env["Path"] ?: "", env, Path.of(System.getProperty("user.home")), windows)
        }
    }
}

/** The result of looking for one tool: the executable found (null = none) and the places that were searched, in order. */
class ToolLookup(val tool: String, val path: String?, val searched: List<String>) {
    val found: Boolean get() = path != null

    /** The error text: the tool, the places searched and the fix. */
    fun message(): String = buildString {
        append("$tool was not found.\nSearched: ${searched.joinToString("; ")}\nFix: ${GoktTools.fix(tool)}\nOr set the path in Settings | Tools | gokotlin.")
    }
}

/** Detection of `gokt`, `go` and `dlv` (P-94). Order of each, first executable wins: the setting, PATH, then the usual install places. */
object GoktTools {
    const val GOKT = "gokt"
    const val GO = "go"
    const val DLV = "dlv"

    fun fix(tool: String): String = when (tool) {
        GOKT -> "install gokt: curl -fsSL https://raw.githubusercontent.com/CaspianVahagn/gokotlin/master/install.sh | sh"
        GO -> "install Go from https://go.dev/dl/"
        else -> "go install github.com/go-delve/delve/cmd/dlv@latest (only needed for Debug)"
    }

    /** One place to search: [label] is what the error names, [dirs] are looked into lazily. */
    private class Step(val label: String, val name: String? = null, val dirs: () -> List<Path>)

    private fun dir(p: Path) = Step(p.toString()) { listOf(p) }

    /** [projectDir] null: a `gokt-jvm` in the project's own tree (a checkout of gokotlin) is not looked for: a repository must not name the program that a `gokt bind` starts (P-683). */
    fun findGokt(setting: String, projectDir: Path?, ctx: ToolContext): ToolLookup {
        val steps = listOf(
            pathStep(ctx),
            ctx.env["GOKT_INSTALL_DIR"]?.takeIf { it.isNotBlank() }?.let { dir(Path.of(it)) },
            dir(ctx.home.resolve(".local/bin")),
            ctx.env["GOBIN"]?.takeIf { it.isNotBlank() }?.let { dir(Path.of(it)) },
            goPathBinStep(ctx),
            projectDir?.let { dir -> Step("cli/build/install/gokt/bin/gokt-jvm above the project", "gokt-jvm") { generateSequence(dir) { it.parent }.map { it.resolve("cli/build/install/gokt/bin") }.toList() } },
        )
        return find(GOKT, setting, steps.filterNotNull(), ctx)
    }

    fun findGo(setting: String, ctx: ToolContext): ToolLookup {
        val steps = listOf(
            pathStep(ctx),
            ctx.env["GOROOT"]?.takeIf { it.isNotBlank() }?.let { dir(Path.of(it).resolve("bin")) },
        ) + ctx.systemGoDirs.map { dir(Path.of(it)) } + listOf(
            versionStep("~/sdk/go*/bin", ctx.home.resolve("sdk"), "go", "bin"),
            versionStep("~/.local/share/mise/installs/go/*/bin", miseInstalls(ctx).resolve("go"), "", "bin"),
            versionStep("~/.asdf/installs/golang/*/go/bin", ctx.home.resolve(".asdf/installs/golang"), "", "go/bin"),
        )
        return find(GO, setting, steps.filterNotNull(), ctx)
    }

    /** [go] is the go executable found (its `go env GOPATH` gives the `bin` dir `go install` writes to), null when none. */
    fun findDlv(setting: String, go: String?, ctx: ToolContext): ToolLookup {
        val steps = listOf(
            pathStep(ctx),
            ctx.env["GOBIN"]?.takeIf { it.isNotBlank() }?.let { dir(Path.of(it)) },
            go?.let { g -> Step("\$(go env GOPATH)/bin") { splitPath(ctx.goPathOf(g).orEmpty()).map { Path.of(it).resolve("bin") } } },
            dir(ctx.home.resolve("go/bin")),
            versionStep("~/.local/share/mise/installs/dlv/*/bin", miseInstalls(ctx).resolve("dlv"), "", "bin"),
            versionStep("~/.local/share/mise/installs/go-github-com-go-delve-delve-cmd-dlv/*/bin", miseInstalls(ctx).resolve("go-github-com-go-delve-delve-cmd-dlv"), "", "bin"),
        )
        return find(DLV, setting, steps.filterNotNull(), ctx)
    }

    private fun miseInstalls(ctx: ToolContext): Path =
        (ctx.env["MISE_DATA_DIR"]?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: ctx.home.resolve(".local/share/mise")).resolve("installs")

    private fun pathStep(ctx: ToolContext) = Step("PATH") { splitPath(ctx.pathVar).map { Path.of(it) } }

    private fun goPathBinStep(ctx: ToolContext) = Step("\$GOPATH/bin or ~/go/bin") {
        val gopath = splitPath(ctx.env["GOPATH"].orEmpty())
        (gopath.ifEmpty { listOf(ctx.home.resolve("go").toString()) }).map { Path.of(it).resolve("bin") }
    }

    /** The children of [parent] named [prefix]<version>, newest version first, each with [sub] below. */
    private fun versionStep(label: String, parent: Path, prefix: String, sub: String) = Step(label) {
        versionDirs(parent, prefix).map { it.resolve(sub) }
    }

    fun splitPath(value: String): List<String> = value.split(File.pathSeparatorChar).filter { it.isNotBlank() }

    /** The directories below [parent] whose name is [prefix] + a version, newest first (compared by number, 1.10 is newer than 1.9). */
    fun versionDirs(parent: Path, prefix: String): List<Path> {
        if (!Files.isDirectory(parent)) return emptyList()
        return Files.newDirectoryStream(parent).use { s -> s.filter { Files.isDirectory(it) && it.fileName.toString().startsWith(prefix) }.toList() }
            .sortedWith { a, b -> compareVersions(b.fileName.toString().removePrefix(prefix), a.fileName.toString().removePrefix(prefix)) }
    }

    /** Numeric components compared one by one; a name without numbers sorts below any with. */
    fun compareVersions(a: String, b: String): Int {
        val x = Regex("\\d+").findAll(a).map { it.value.toBigInteger() }.toList()
        val y = Regex("\\d+").findAll(b).map { it.value.toBigInteger() }.toList()
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrNull(i) ?: java.math.BigInteger.valueOf(-1)).compareTo(y.getOrNull(i) ?: java.math.BigInteger.valueOf(-1))
            if (c != 0) return c
        }
        return 0
    }

    private fun executableIn(dir: Path, name: String, windows: Boolean): Path? {
        val names = if (windows) listOf("$name.exe", "$name.bat", "$name.cmd") else listOf(name)
        return names.map { dir.resolve(it) }.firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) }
    }

    private fun find(tool: String, setting: String, steps: List<Step>, ctx: ToolContext): ToolLookup {
        // a path set by hand is the choice of the user: no silent fallback when it is wrong
        if (setting.isNotBlank()) {
            val p = Path.of(setting)
            val ok = Files.isRegularFile(p) && Files.isExecutable(p)
            return ToolLookup(tool, if (ok) setting else null, listOf("the setting \"$setting\"" + if (ok) "" else " (not an executable file)"))
        }
        val searched = mutableListOf<String>()
        for (step in steps) {
            val dirs = try { step.dirs() } catch (_: Exception) { emptyList() }
            searched += step.label
            for (d in dirs) executableIn(d, step.name ?: tool, ctx.windows)?.let { return ToolLookup(tool, it.toString(), searched) }
        }
        return ToolLookup(tool, null, searched)
    }

    /** `go env GOPATH`, first 5 seconds; null when go cannot be run. */
    fun goEnvGopath(go: String): String? = try {
        val p = ProcessBuilder(go, "env", "GOPATH").redirectErrorStream(false).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        if (p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0) out.ifEmpty { null } else { p.destroyForcibly(); null }
    } catch (_: Exception) { null }

    /** The tools of one launch: gokt always, go always, dlv for Debug. */
    class Resolved(val gokt: String?, val go: String?, val dlv: String?, val missing: List<ToolLookup>) {
        val ok: Boolean get() = missing.isEmpty()
        fun message(): String = missing.joinToString("\n\n") { it.message() }
    }

    fun resolve(goktSetting: String, goSetting: String, dlvSetting: String, projectDir: Path?, debug: Boolean, ctx: ToolContext): Resolved {
        val gokt = findGokt(goktSetting, projectDir, ctx)
        val go = findGo(goSetting, ctx)
        val dlv = if (debug) findDlv(dlvSetting, go.path, ctx) else null
        return Resolved(gokt.path, go.path, dlv?.path, listOfNotNull(gokt, go, dlv).filter { !it.found })
    }
}
