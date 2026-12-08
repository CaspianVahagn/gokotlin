package gokotlin.cli

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintStream
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path

/** What `gokt debug` was asked for (S8-08): the Delve API address, the `File.kt:line` breakpoints and the program arguments. */
class DebugOptions(val listen: String = "127.0.0.1:2345", val breaks: List<String> = emptyList(), val args: List<String> = emptyList())

/** A running headless Delve with the program loaded and stopped at its entry; a client attaches to [address] (`dlv connect`, an IDE's "Go Remote"). */
class DebugSession(val process: Process, val address: String, val breakpoints: List<String>) : AutoCloseable {
    fun awaitExit(): Int = process.waitFor()
    override fun close() { process.destroy(); process.waitFor() }
}

/** The debug build and the headless Delve of `gokt debug` and `gokt build --debug` (S8-08, docs/debugging.md). */
object Debugger {
    private const val NO_DLV = "dlv (Delve) not found on PATH or in \$(go env GOPATH)/bin: go install github.com/go-delve/delve/cmd/dlv@latest"

    /** `dlv` on `PATH`, else `$(go env GOPATH)/bin/dlv` (as the debug stage of the test runner does); null when there is none. */
    fun findDlv(): Path? {
        System.getenv("PATH").orEmpty().split(java.io.File.pathSeparator).filter { it.isNotEmpty() }.map { Path.of(it).resolve("dlv") }.firstOrNull { Files.isExecutable(it) }?.let { return it }
        val gopath = try {
            ProcessBuilder("go", "env", "GOPATH").redirectErrorStream(true).start().let { p -> p.inputStream.readBytes().toString(Charsets.UTF_8).trim().also { p.waitFor() } }
        } catch (e: java.io.IOException) { return null }
        return gopath.substringBefore(java.io.File.pathSeparator).takeIf { it.isNotEmpty() }?.let { Path.of(it, "bin", "dlv") }?.takeIf { Files.isExecutable(it) }
    }

    /** Where the debug build of [layout] puts its binary. */
    fun binary(layout: ProjectLayout): Path = layout.root.resolve("build/gokt/debug/" + layout.genDir.substringAfterLast('/'))

    /**
     * `go build -gcflags=all=-N -l` (no optimisation and no inlining, so that every line can be stepped) of the program of an already generated [layout] (with absolute `//line` paths,
     * see [Gokt.build]). Returns the binary, or null after a message on [err].
     */
    fun compile(layout: ProjectLayout, err: PrintStream = System.err, tags: List<String> = emptyList()): Path? {
        if (!layout.isProgram) { err.println("gokt: nothing to debug: no file declares fun main"); return null }
        val bin = binary(layout)
        Files.createDirectories(bin.parent)
        val pb = ProcessBuilder(listOf("go", "build", "-gcflags=all=-N -l") + Gokt.tagArgs(tags) + listOf("-o", bin.toString(), layout.goTarget)).directory(layout.root.toFile()).redirectErrorStream(true)
        pb.environment().putIfAbsent("GOWORK", "off")
        pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
        return try {
            val p = pb.start()
            val output = p.inputStream.readBytes().toString(Charsets.UTF_8)
            if (p.waitFor() != 0) { err.print(output); err.println("gokt: go build failed"); null } else bin
        } catch (e: java.io.IOException) { err.println("gokt: cannot run go: ${e.message}. Is Go installed and on PATH?"); null }
    }

    /** The source file that a `--break File.kt:12` names: [spec] before the last `:` is a path suffix of exactly one source of the project. */
    fun resolveBreak(layout: ProjectLayout, spec: String): Pair<Path, Int> {
        val i = spec.lastIndexOf(':')
        val line = spec.substring(i + 1).toIntOrNull()
        if (i <= 0 || line == null || line < 1) throw ProjectException("--break expects File.kt:<line>, got '$spec'")
        val name = spec.substring(0, i).replace('\\', '/')
        val found = layout.sources.filter { s -> val p = s.toString().replace('\\', '/'); p == name || p.endsWith("/$name") }
        if (found.isEmpty()) throw ProjectException("--break $spec: no source file matches '$name' below ${layout.root.resolve("src/main/kotlin")}")
        if (found.size > 1) throw ProjectException("--break $spec: '$name' is ambiguous, give more of the path:\n" + found.joinToString("\n") { "  ${layout.root.relativize(it)}" })
        return found.single() to line
    }

    /**
     * Starts `dlv exec <binary> --headless --api-version=2 --accept-multiclient --listen <listen> -- args`, waits until it listens, sets the `--break` breakpoints through its
     * JSON-RPC API (they stay for every client that attaches later: Delve keeps them in the server) and returns with the program stopped at its entry. Output of Delve and of the
     * program goes to [out]. Null after a message on [err].
     */
    fun start(layout: ProjectLayout, binary: Path, options: DebugOptions, out: PrintStream = System.out, err: PrintStream = System.err): DebugSession? {
        val dlv = findDlv() ?: run { err.println("gokt: $NO_DLV"); return null }
        val breaks = try { options.breaks.map { resolveBreak(layout, it) } } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return null }
        val cmd = listOf(dlv.toString(), "exec", binary.toString(), "--headless", "--api-version=2", "--accept-multiclient", "--listen", options.listen) +
            if (options.args.isEmpty()) emptyList() else listOf("--") + options.args
        val pb = ProcessBuilder(cmd).directory(layout.root.toFile()).redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.INHERIT)
        val process = try { pb.start() } catch (e: java.io.IOException) { err.println("gokt: cannot start dlv: ${e.message}"); return null }
        val reader = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8))
        var address: String? = null
        val early = ArrayList<String>()
        while (address == null) {
            val line = reader.readLine() ?: break
            early += line
            address = LISTENING.find(line)?.groupValues?.get(1)
        }
        if (address == null) { early.forEach(err::println); err.println("gokt: dlv exited before it listened"); process.destroy(); return null }
        early.forEach(out::println)
        // what Delve and the program print from now on, while the session lives
        Thread { reader.lineSequence().forEach(out::println) }.also { it.isDaemon = true }.start()
        val session = DebugSession(process, address, breaks.map { (f, l) -> "${f.fileName}:$l" })
        try {
            DelveClient.connect(address).use { c ->
                for ((file, line) in breaks) {
                    val reply = c.call("RPCServer.CreateBreakpoint", """{"Breakpoint":{"file":${jsonString(file.toAbsolutePath().toString())},"line":$line}}""")
                    if (!reply.ok) { err.println("gokt: dlv refused the breakpoint $file:$line: ${reply.error}"); session.close(); return null }
                }
            }
        } catch (e: java.io.IOException) { err.println("gokt: cannot talk to dlv at $address: ${e.message}"); session.close(); return null }
        return session
    }

    /** The text printed for the user after [start]. */
    fun attachInstructions(session: DebugSession): String = buildString {
        appendLine("gokt: Delve listens on ${session.address} (program stopped at its entry; breakpoints: ${session.breakpoints.ifEmpty { listOf("none") }.joinToString()})")
        appendLine("  terminal : dlv connect ${session.address}   then: continue")
        appendLine("  GoLand / IntelliJ + Go plugin : Run | Edit Configurations | Go Remote, host ${session.address.substringBeforeLast(':')}, port ${session.address.substringAfterLast(':')}")
        append("  VS Code  : a \"request\": \"attach\", \"mode\": \"remote\" launch configuration (docs/debugging.md)")
    }

    private val LISTENING = Regex("""API server listening at: (\S+)""")

    internal fun jsonString(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }
}

/** A reply of Delve's JSON-RPC server: [raw] is the line, [error] the text of a non-null `error`. */
class DelveReply(val raw: String) {
    val error: String? = Regex(""""error":"((?:[^"\\]|\\.)*)"""").find(raw)?.groupValues?.get(1)
    val ok: Boolean get() = error == null && !raw.contains("\"error\":{")

    /** The `file` and `line` of `result.State.currentThread` (or `result.currentThread`), the position of the stop; null when the target is not stopped on a thread. */
    fun stopLocation(): Pair<String, Int>? =
        Regex(""""currentThread":\{[^{}]*?"file":"((?:[^"\\]|\\.)*)","line":(\d+)""").find(raw)?.let { it.groupValues[1].replace("\\\\", "\\") to it.groupValues[2].toInt() }

    /** The `exited` flag of the state. */
    val exited: Boolean get() = Regex(""""exited":true""").containsMatchIn(raw)
}

/** A client of Delve's JSON-RPC v2 API over TCP, enough for `gokt debug` and its test (one request at a time, one reply per line). */
class DelveClient private constructor(private val socket: Socket) : AutoCloseable {
    private val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
    private var id = 0

    /** Calls [method] (`RPCServer.State`) with the one parameter object [params] (JSON) and waits for the reply; `RPCServer.Command` blocks until the target stops. */
    fun call(method: String, params: String = "{}"): DelveReply {
        id++
        socket.getOutputStream().write("""{"method":"$method","params":[$params],"id":$id}""".toByteArray())
        socket.getOutputStream().flush()
        return DelveReply(reader.readLine() ?: throw java.io.IOException("dlv closed the connection"))
    }

    override fun close() = socket.close()

    companion object {
        fun connect(address: String): DelveClient = DelveClient(Socket(address.substringBeforeLast(':').trim('[', ']').ifEmpty { "127.0.0.1" }, address.substringAfterLast(':').toInt()))
    }
}
