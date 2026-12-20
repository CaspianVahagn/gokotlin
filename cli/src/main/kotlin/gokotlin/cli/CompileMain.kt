package gokotlin.cli

import gokotlin.driver.LinePaths
import gokotlin.driver.ProjectConfig
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

/** A compile request that cannot be read or is not for this toolchain: one line `gokt: <message>`, exit 2. */
class RequestException(message: String) : RuntimeException(message)

/**
 * A compile request of the native `gokt` (P-252a, ADR-0033 amendment "P-252"): the project as the launcher resolved it (layout, `gokt.yaml`, dependencies, `go.mod` already
 * prepared), so that the JVM only compiles. Written by `launcher/src/main/kotlin/CompileRequest.kt` to `build/gokt/request.json`: UTF-8 JSON, every path absolute, the source
 * lists sorted, the libraries in resolution order (`path:` ones as `gokt.yaml` lists them, then the `module:` ones by module path). The fields are the ones of the ADR; [FORMAT]
 * is bumped when one changes meaning, and a request of another format is refused with one line that names both versions ([parse]).
 */
class CompileRequest(
    val format: Int,
    /** The version of the `gokt` that wrote the request. */
    val gokt: String,
    val root: Path,
    val module: String,
    val gen: Path,
    /** `program:` of `gokt.yaml`, null when unset. */
    val program: String?,
    val sources: List<Path>,
    val tests: List<Path>,
    val uncompiledTests: List<Path>,
    val resources: Path,
    val libraries: List<Library>,
    val transitive: Boolean,
    val extra: List<String>,
    /** `bind.nonNull` of the project and its libraries, merged. */
    val nonNull: List<String>,
    val tags: List<String>,
    val cache: Path,
    val linePaths: LinePaths,
    val exportCheck: Boolean,
    val response: Path,
    /**
     * P-252b: the staging directory of `gokt export` when the request has `"targets": {"export": "<dir>"}`: the packages go to `<dir>/<Kotlin package path>` in export mode
     * ([Export.compile]); null for `"targets": "gen"`.
     */
    val exportStage: Path? = null,
    /**
     * P-253: the stub files the native `gokt` bound and generated (the Go packages' stubs, sorted, then the extension sources); the compile reads them and binds nothing. Null
     * when the request has no `stubs` member: a `gokt` before P-253, or one of another version, or the hidden `gokt build-request` (which only shows the resolution). P-260:
     * the toolchain has no binder of its own any more, so [CompileMain] refuses such a request in one line ([noStubs], ADR-0033 "Implemented: P-260"); the member stays
     * optional in the format, which is not bumped.
     */
    val stubs: List<Path>? = null,
    /**
     * P-296 (ADR-0052): the `.kt` files of `src/testFixtures/kotlin` when the build compiles the tests, sorted. An optional member, the format is not bumped: absent means none.
     */
    val fixtures: List<Path> = emptyList(),
    /**
     * P-198e: `gokt build --no-cache`: the libraries are compiled in library mode without reading the library cache (ADR-0045 B' rule 5: the same path, so the same bytes).
     * An optional member, the format is not bumped: absent means false (a `gokt` before P-198e).
     */
    val noCache: Boolean = false,
    /**
     * P-401 (ADR-0057): `gokt build --prod` with `prod.devirtualize` on (the default): the program is compiled with its closed world, a call on a receiver whose class has
     * one implementation is a direct call of it. An optional member, the format is not bumped: absent means false (a dev build, or a `gokt` before P-401, whose prod
     * build was the profile only).
     */
    val devirtualize: Boolean = false,
) {
    companion object {
        /** The request format this toolchain reads; the launcher finds it in the cli jar ([FORMAT_RESOURCE]) before it writes a request. */
        const val FORMAT = 1

        /** The resource of the cli jar that holds [FORMAT] (one line): a toolchain without it predates compile requests and gets the argv of `gokt` (ADR-0033, decision 3 of P-252). */
        const val FORMAT_RESOURCE = "gokotlin/cli/compile-request-format"

        fun read(file: Path): CompileRequest {
            val text = try { Files.readString(file) } catch (e: java.io.IOException) { throw RequestException("cannot read the compile request $file: ${e.message}") }
            return parse(text, file)
        }

        fun parse(text: String, file: Path): CompileRequest {
            val json = try { Json.parse(text) } catch (e: JsonException) {
                throw RequestException("the compile request $file is no JSON: ${e.message}")
            } catch (e: IndexOutOfBoundsException) {
                throw RequestException("the compile request $file is no JSON: it ends too early")
            }
            val o = json as? Map<*, *> ?: throw RequestException("the compile request $file is no JSON object")
            val writer = o["gokt"] as? String ?: "unknown"
            val format = (o["format"] as? Long)?.toInt() ?: throw RequestException("the compile request $file has no format")
            if (format != FORMAT) {
                throw RequestException("this toolchain (gokotlin ${BuildInfo.goVersion}) reads compile requests of format $FORMAT; the request is format $format, written by gokt $writer: use gokt ${BuildInfo.goVersion}")
            }
            fun fail(what: String): Nothing = throw RequestException("the compile request $file (format $format, gokt $writer): $what")
            fun str(m: Map<*, *>, k: String): String = m[k] as? String ?: fail("'$k' is not a string")
            fun strOrNull(m: Map<*, *>, k: String): String? = if (m[k] == null) null else str(m, k)
            fun bool(m: Map<*, *>, k: String): Boolean = m[k] as? Boolean ?: fail("'$k' is not true or false")
            fun strings(m: Map<*, *>, k: String): List<String> = (m[k] as? List<*> ?: fail("'$k' is not a list")).map { it as? String ?: fail("'$k' holds a value that is not a string") }
            fun path(m: Map<*, *>, k: String): Path = Path.of(str(m, k)).also { if (!it.isAbsolute) fail("'$k' is not an absolute path: $it") }
            fun paths(m: Map<*, *>, k: String): List<Path> = strings(m, k).map { Path.of(it).also { p -> if (!p.isAbsolute) fail("'$k' holds a relative path: $p") } }
            fun obj(m: Map<*, *>, k: String): Map<*, *> = m[k] as? Map<*, *> ?: fail("'$k' is not an object")
            if (str(o, "command") != "compile") fail("the command '${o["command"]}' is not one this toolchain runs (compile)")
            val targets = o["targets"]
            val exportStage = when {
                targets == "gen" -> null
                targets is Map<*, *> && targets.keys == setOf("export") -> path(targets, "export")
                else -> fail("the targets ${o["targets"]} are not ones this toolchain writes (gen, or {\"export\": <dir>})")
            }
            val libraries = (o["libraries"] as? List<*> ?: fail("'libraries' is not a list")).map { l ->
                val m = l as? Map<*, *> ?: fail("a library is not an object")
                Library(str(m, "name"), str(m, "module"), strOrNull(m, "version"), path(m, "dir"), path(m, "sourceDir"), paths(m, "sources"), path(m, "resources"))
            }
            val bind = obj(o, "bind")
            val linePaths = when (val v = str(o, "linePaths")) {
                "relative" -> LinePaths.RELATIVE
                "absolute" -> LinePaths.ABSOLUTE
                "none" -> LinePaths.NONE
                else -> fail("linePaths '$v' is not relative, absolute or none")
            }
            return CompileRequest(
                format, writer, path(o, "root"), str(o, "module"), path(o, "gen"), strOrNull(o, "program"), paths(o, "sources"), paths(o, "tests"), paths(o, "uncompiledTests"),
                path(o, "resources"), libraries, bool(bind, "transitive"), strings(bind, "extra"), strings(bind, "nonNull"), strings(bind, "tags"), path(bind, "cache"), linePaths,
                bool(o, "exportCheck"), path(o, "response"), exportStage, if (o["stubs"] == null) null else paths(o, "stubs"), if (o["fixtures"] == null) emptyList() else paths(o, "fixtures"),
                if (o["noCache"] == null) false else bool(o, "noCache"),
                if (o["devirtualize"] == null) false else bool(o, "devirtualize"),
            )
        }
    }

    /**
     * P-260: the line for a request without `"stubs"` (exit 2): the stubs follow the stdlib annotations of their compiler and the bind JSON of its `gokt-bind`, so only the
     * native `gokt` of this toolchain's version writes the stubs this compiler reads, and it always names them.
     */
    fun noStubs(file: Path): String =
        "the compile request $file (gokt $gokt) names no Go binding stubs: this toolchain (gokotlin ${BuildInfo.goVersion}) compiles with the stubs of the native gokt of its own " +
            "version and binds nothing itself: use gokt ${BuildInfo.goVersion} (go install github.com/CaspianVahagn/gokotlin/gokt@${BuildInfo.goVersion})"

    /** The settings the compile reads, as `gokt.yaml` would give them; the native `gokt` resolved them (sources, tests and dependencies are in the request itself). */
    val config: ProjectConfig get() = ProjectConfig(bindTransitive = transitive, bindExtra = extra, bindNonNull = nonNull, buildTags = tags, program = program)
}

/**
 * The JVM end of a compile request (P-252a): `java -cp <toolchain> gokotlin.cli.CompileMain <request.json>`, or a request `["compile-request", "<path>"]` of the warm worker
 * ([WorkerEntry]). It reads nothing but the request and the files it lists (no `gokt.yaml`, no walk of the project tree): the parse of the sources ([ProjectLayout.of]: the program,
 * the Go package targets and the layout checks, which need it, ADR finding 5), the binding and the compile ([Gokt.compile]); then the response for the launcher
 * (`{"format":1,"exit":0,"program":"gen/cmd/app","goPackage":"main","packages":[...]}`). Diagnostics go to stderr as for `gokt build`. Exit 0, 1 (project or compile errors), 2
 * (a request that cannot be read or is not of this toolchain's format, or an internal error). Kept small: the unit a later native image would build.
 */
object CompileMain {
    /** The kind of the worker request (its first argument; the second is the request file). */
    const val WORKER_KIND = "compile-request"

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size != 1) { System.err.println("usage: java -cp <gokotlin toolchain> gokotlin.cli.CompileMain <request.json>"); exitProcess(2) }
        // P-260: no gokt-bind to provide ([BindSetup]): the native gokt bound the packages and the request names the stubs
        val env = System.getenv()
        val code = run(Path.of(args[0]).toAbsolutePath(), System.err, env)
        // P-250: a missing or refused start-up cache is created in the background for the next compile
        AotCache.afterCommand(listOf("build"), env)
        exitProcess(code)
    }

    /** Runs the request in [file] with the environment [env] (of the Go tools that the compile starts); messages to [err]. Returns the exit code; the response is written for 0 and 1. */
    fun run(file: Path, err: PrintStream, env: Map<String, String>): Int {
        val request = try { CompileRequest.read(file) } catch (e: RequestException) { err.println("gokt: ${e.message}"); return 2 }
        // P-260: the native gokt of this version binds and names the stubs; a request without them comes from another gokt (or from `gokt build-request`), and this toolchain
        // has no binder of its own: one line naming both versions, as for a request of another format
        val stubs = request.stubs ?: run { err.println("gokt: ${request.noStubs(file)}"); return 2 }
        val layout = try {
            ProjectLayout.of(request.root, request.module, request.config, request.sources, request.tests, request.libraries, request.fixtures)
        } catch (e: ProjectException) {
            err.println("gokt: ${e.message}")
            return respond(request, 1, null, err)
        }
        val stage = request.exportStage
        // P-401: an export never has a closed world (ADR-0057 rule 3); the launcher refuses `--prod` with `--export-check`, and an export request ignores the member
        val code = if (stage == null) Gokt.compile(layout, stubs, err, env, request.gen, request.resources, request.linePaths, request.exportCheck, Gokt.LibraryCacheUse(request.cache, !request.noCache, request.tags), request.devirtualize && !request.exportCheck)
        // P-252b: `gokt export`; the launcher packages the staged tree (go.mod, api.txt, README, --check) itself
        else Export.compile(layout, stubs, stage, request.resources, request.linePaths, err, env)
        return respond(request, code, if (code == 0) layout else null, err)
    }

    /** Writes the response of [request] and returns [code] (2 when the response cannot be written). */
    private fun respond(request: CompileRequest, code: Int, layout: ProjectLayout?, err: PrintStream): Int {
        val text = responseJson(code, layout, request.exportStage)
        return try {
            Files.createDirectories(request.response.parent)
            Files.writeString(request.response, text)
            code
        } catch (e: java.io.IOException) {
            err.println("gokt: cannot write the compile response ${request.response}: ${e.message}")
            2
        }
    }

    /**
     * The response: the exit code and, after a successful compile, the program's directory below the root (null for a library), its Go package and every Kotlin package's target;
     * for an export ([exportStage], P-252b) the targets of the export, the program's directory being the hidden one in the stage that the export leaves out. P-252b: `toolchain`
     * and `kotlin` name this toolchain's versions (`gokt export` writes them into `go.mod` and the README, as the command line does).
     */
    internal fun responseJson(code: Int, layout: ProjectLayout?, exportStage: Path? = null): String {
        val sb = StringBuilder()
        sb.append("{\"format\":").append(CompileRequest.FORMAT).append(",\"exit\":").append(code)
        val program = when {
            layout == null || !layout.isProgram -> null
            exportStage == null -> layout.genDir
            else -> layout.root.relativize(exportStage.resolve(ProjectLayout.EXPORT_PROGRAM_DIR)).toString().replace('\\', '/')
        }
        sb.append(",\"program\":").append(if (program != null) quote(program) else "null")
        sb.append(",\"goPackage\":").append(if (layout != null) quote(layout.goPackage) else "null")
        sb.append(",\"toolchain\":").append(quote(BuildInfo.version)).append(",\"kotlin\":").append(quote(BuildInfo.kotlin))
        sb.append(",\"packages\":[")
        if (layout != null) {
            layout.kotlinPackages.forEachIndexed { i, p ->
                val t = if (exportStage == null) layout.target(p) else layout.exportTarget(p, exportStage)
                if (i > 0) sb.append(',')
                sb.append("{\"kotlin\":").append(quote(p)).append(",\"importPath\":").append(quote(t.importPath)).append(",\"dir\":").append(quote(t.dir.toString())).append('}')
            }
        }
        return sb.append("]}\n").toString()
    }

    private fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }
}
