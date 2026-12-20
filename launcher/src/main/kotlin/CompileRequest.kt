import go.archive.zip.openReader
import go.io.readAll
import go.os.remove
import go.path.filepath.base
import go.path.filepath.join

/**
 * P-252a: the compile request of the native `gokt` to the JVM compiler (ADR-0033 amendment "P-252"): `build/gokt/request.json`, read by `gokotlin.cli.CompileMain`
 * (cli/.../CompileMain.kt). UTF-8 JSON, every path absolute, the file lists sorted, the libraries in resolution order, so that the same project gives the same bytes.
 * The JVM answers in `build/gokt/response.json`: the exit code, the program's directory, the Go package and the target of every Kotlin package (ADR finding 5: the targets
 * need the parse of the sources and stay in the JVM).
 */

/** The request format this `gokt` writes; a toolchain says which one it reads in its cli jar ([toolchainRequestFormat]). */
const val REQUEST_FORMAT = 1

/** The resource of the cli jar that holds the request format of the toolchain (`CompileRequest.FORMAT_RESOURCE`). */
const val REQUEST_FORMAT_RESOURCE = "gokotlin/cli/compile-request-format"

/**
 * The request format that the toolchain on [classpath] reads, from the resource [REQUEST_FORMAT_RESOURCE] of its cli jar (`cli-<version>.jar`); null when it has none: a toolchain
 * from before P-252a, which gets the command line of `gokt` as before (ADR-0033 decision 3 of P-252). An unreadable value is 0 (a mismatch, said in one line).
 */
fun toolchainRequestFormat(classpath: String): Int? {
    for (entry in classpath.split(pathListSeparator())) {
        val name = base(entry)
        if (!name.startsWith("cli-") || !name.endsWith(".jar") || !isRegularFile(entry)) continue
        val z = try {
            openReader(entry)
        } catch (e: GoError) {
            return null
        }
        try {
            for (f in z.file) {
                if (f.name != REQUEST_FORMAT_RESOURCE) continue
                val rc = f.open()
                try {
                    return readAll(rc).decodeToString().trim().toIntOrNull() ?: 0
                } finally {
                    rc.close()
                }
            }
        } catch (e: GoError) {
            return 0
        } finally {
            z.close()
        }
        return null
    }
    return null
}

/** The line for a toolchain of [version] that reads request format [format] instead of [REQUEST_FORMAT]: the `gokt` of that version writes what it reads. */
fun requestFormatMismatch(version: String, format: Int): String =
    "gokotlin ${goVersionOf(version)} reads compile requests of format $format, this gokt ($GOKT_GO_VERSION) writes format $REQUEST_FORMAT: use gokt ${goVersionOf(version)} (go install github.com/CaspianVahagn/gokotlin/gokt@${goVersionOf(version)})"

/**
 * What a build asks of the compile, besides the project. [linePaths] is `relative`, `absolute` (`gokt debug`, `build --debug`, P-252b) or `none` (`gokt export --no-line`).
 * [exportStage]: the staging directory of `gokt export` (`"targets": {"export": <dir>}`, P-252b), null for `"targets": "gen"`.
 * [stubs] (P-253): the stub files the native `gokt` made ([compileStubs]); the JVM binds nothing. Null only for the hidden `build-request`, which shows the resolution: P-260,
 * a toolchain refuses a request without stubs (`CompileRequest.noStubs`).
 * [noCache] (P-198e): `gokt build --no-cache`, the libraries are compiled without reading the library cache (ADR-0045 B' rule 5).
 * [devirtualize] (P-401, ADR-0057): `gokt build --prod` with `prod.devirtualize` on, the program is compiled as a closed world ([devirtualizes]).
 */
class CompileOptions(val transitive: Boolean, val tags: List<String>, val exportCheck: Boolean, val linePaths: String = "relative", val exportStage: String? = null, val stubs: List<String>? = null, val noCache: Boolean = false, val devirtualize: Boolean = false)

private fun jsonList(items: List<String>): String = "[" + items.joinToString(",") { jsonString(it) } + "]"

private fun jsonOrNull(text: String?): String = if (text == null) "null" else jsonString(text)

fun requestFile(project: ResolvedProject): String = join(project.work, "request.json")

fun responseFile(project: ResolvedProject): String = join(project.work, "response.json")

/** The request for [project] with [options], as JSON text (one member per line, in the order of the ADR). */
fun compileRequestJson(project: ResolvedProject, options: CompileOptions): String {
    val lines = ArrayList<String>()
    lines.add("\"format\": $REQUEST_FORMAT")
    lines.add("\"gokt\": ${jsonString(GOKT_GO_VERSION)}")
    lines.add("\"command\": \"compile\"")
    lines.add("\"root\": ${jsonString(project.root)}")
    lines.add("\"module\": ${jsonString(project.module)}")
    lines.add("\"work\": ${jsonString(project.work)}")
    lines.add("\"gen\": ${jsonString(project.gen)}")
    lines.add("\"program\": ${jsonOrNull(project.config.program)}")
    val stage = options.exportStage
    lines.add("\"targets\": " + if (stage == null) "\"gen\"" else "{\"export\": ${jsonString(stage)}}")
    lines.add("\"sources\": ${jsonList(project.mainSources)}")
    lines.add("\"tests\": ${jsonList(project.testSources)}")
    // P-296 (ADR-0052): an optional member, no new format; only a build with the tests has fixtures
    // P-307: the fixtures of the `path:` libraries are listed too (they are also in the library's `sources`)
    if (project.allFixtureSources.isNotEmpty()) lines.add("\"fixtures\": ${jsonList(project.allFixtureSources)}")
    lines.add("\"uncompiledTests\": ${jsonList(project.uncompiledTests)}")
    lines.add("\"resources\": ${jsonString(join(project.root, GoktYaml.RESOURCES))}")
    val libraries = project.libraries.map { l ->
        "{\"name\": ${jsonString(l.name)}, \"module\": ${jsonString(l.module)}, \"version\": ${jsonOrNull(l.version)}, \"dir\": ${jsonString(l.dir)}, " +
            "\"sourceDir\": ${jsonString(l.sourceDir)}, \"sources\": ${jsonList(l.sources)}, \"resources\": ${jsonString(l.resourcesDir)}}"
    }
    lines.add("\"libraries\": [" + libraries.joinToString(", ") + "]")
    lines.add(
        "\"bind\": {\"transitive\": ${options.transitive}, \"extra\": ${jsonList(project.config.bindExtra)}, \"nonNull\": ${jsonList(project.bindNonNull)}, " +
            "\"tags\": ${jsonList(options.tags)}, \"cache\": ${jsonString(bindCacheDir(project.root))}}",
    )
    // P-253: an optional member, no new format: a toolchain before P-260 that does not know it ignores it and binds itself; one of P-260 or later refuses a request without it
    if (options.stubs != null) lines.add("\"stubs\": ${jsonList(options.stubs)}")
    lines.add("\"linePaths\": ${jsonString(options.linePaths)}")
    lines.add("\"exportCheck\": ${options.exportCheck}")
    // P-198e: an optional member, no new format: a toolchain before P-198e ignores it, absent means false
    if (options.noCache) lines.add("\"noCache\": true")
    // P-401: an optional member, no new format: a toolchain before P-401 ignores it (its prod build was the profile only), absent means false
    if (options.devirtualize) lines.add("\"devirtualize\": true")
    lines.add("\"response\": ${jsonString(responseFile(project))}")
    return "{\n  " + lines.joinToString(",\n  ") + "\n}\n"
}

/**
 * The answer of the JVM compiler: [program] is the directory of the `main` package below the root (`gen/cmd/app`; for an export the hidden directory in the stage that the
 * export leaves out), null for a library. [toolchain] and [kotlin] are the versions of the compiler that answered (P-252b, null from a toolchain of P-252a).
 */
class CompileResponse(val exit: Int, val program: String?, val goPackage: String?, val toolchain: String? = null, val kotlin: String? = null)

fun parseCompileResponse(text: String): CompileResponse {
    val v = parseJson(text)
    if (v !is JsonObject) throw JsonException("not a JSON object")
    val format = v.int("format") ?: throw JsonException("no format")
    if (format != REQUEST_FORMAT) throw JsonException("format $format, this gokt reads $REQUEST_FORMAT")
    return CompileResponse(v.int("exit") ?: throw JsonException("no exit code"), v.string("program"), v.string("goPackage"), v.string("toolchain"), v.string("kotlin"))
}

/**
 * Compiles [project]: writes the request, sends it to the compiler daemon of the toolchain (P-254, [compileViaDaemon]) or, when that cannot take it, starts
 * `java <options> -cp <classpath> gokotlin.cli.CompileMain <request>` (the options and the start-up cache of P-250, `JAVA_HOME` and the binder's environment as for a command
 * line), and reads the response. The exit code of the JVM and the response (null when the compile failed).
 */
fun compileViaJvm(s: Settings, version: String, classpath: String, project: ResolvedProject, options: CompileOptions, tui: gokotlin.tui.Tui?): Pair<Int, CompileResponse?> {
    // P-252c: started by a JVM front end, which compiles the request itself
    val server = s.compileServer
    val address = server?.address
    val token = server?.token
    if (server != null && address != null && token != null) return compileViaServer(address, token, project, options)
    val request = requestFile(project)
    val response = responseFile(project)
    writeText(request, compileRequestJson(project, options))
    if (exists(response)) remove(response)
    // P-254: the compiler daemon of this toolchain (started when none runs); null: it cannot take this compile, which then runs in a JVM of its own
    val viaDaemon = compileViaDaemon(s, version, classpath, project, tui)
    if (viaDaemon != null) return viaDaemon
    val jdk = ensureJdk(s, tui)
    val java = join(jdk.home, "bin", javaExecutable())
    val env = listOf("JAVA_HOME=${jdk.home}") + bindEnvironment(s, version)
    val code = runInherited(java, compilerOptions(s, java, classpath) + listOf("-cp", classpath, "gokotlin.cli.CompileMain", request), env, null)
    if (code != 0) return Pair(code, null)
    val answer = try {
        parseCompileResponse(readText(response))
    } catch (e: JsonException) {
        note("the compiler's response $response cannot be read: ${e.message}")
        return Pair(2, null)
    } catch (e: GoError) {
        note("the compiler wrote no response ($response): ${e.message}")
        return Pair(2, null)
    }
    return Pair(answer.exit, answer)
}
