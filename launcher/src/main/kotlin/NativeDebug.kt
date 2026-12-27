import go.bufio.newScanner
import go.bytes.Buffer
import go.net.dial
import go.os.environ
import go.os.exec.command
import go.os.exec.lookPathResult
import go.os.interrupt
import go.os.Signal
import go.os.signal.notify
import go.os.signal.stop
import go.os.stdin
import go.path.filepath.base
import go.path.filepath.join
import go.regexp.mustCompile
import go.syscall.SIGTERM
import go.time.Second
import go.time.after

/**
 * P-252b: `gokt debug` and `gokt build --debug` of a toolchain that reads compile requests (ADR-0033 amendment "P-252"). The build is the one of `gokt build` with absolute
 * `//line` paths ([buildThroughRequest] with `debug`); then, here: the program with `go build -gcflags=all=-N -l` ([debugBinary]), and for `debug` a headless Delve with the
 * program stopped at its entry, the `--break` breakpoints set through its JSON-RPC API, the lines that say how to attach, and the wait until Delve ends ([debugProgram]). The
 * messages are the ones of the JVM CLI's `Debugger` (cli/.../Debug.kt), which keeps its copy for the JVM's other callers until P-252c.
 */

/** The Delve API address of `gokt debug` without `--listen`. */
const val DEFAULT_LISTEN = "127.0.0.1:2345"

const val NO_DLV = "dlv (Delve) not found on PATH or in \$(go env GOPATH)/bin: go install github.com/go-delve/delve/cmd/dlv@latest"

private val delveListening = mustCompile("""API server listening at: (\S+)""")

/** `dlv` on `PATH`, else `$(go env GOPATH)/bin/dlv` (`Debugger.findDlv`); null when there is none. */
fun findDlv(): String? {
    val onPath = lookPathResult("dlv").getOrNull()
    if (onPath != null) return onPath
    val gopath = captureAll("go", listOf("env", "GOPATH")) ?: return null
    val first = gopath.substringBefore(pathListSeparator())
    if (first.isEmpty()) return null
    // a path with a separator: LookPath checks that file itself (a regular file with an executable bit)
    return lookPathResult(join(first, "bin", "dlv")).getOrNull()
}

/** Where the debug build of the program [program] (`./gen/cmd/app`) of [project] goes (`Debugger.binary`). */
fun debugBinaryPath(project: ResolvedProject, program: String): String = join(project.work, "debug", base(program))

/**
 * `go build -gcflags=all=-N -l` (no optimisation, no inlining: every line can be stepped) of [program] with [tags] (`Debugger.compile`): the binary, or null after the output
 * of go and `gokt: go build failed`.
 */
fun debugBinary(project: ResolvedProject, program: String, tags: List<String>): String? {
    val binary = debugBinaryPath(project, program)
    ensureDir(parentOf(binary))
    val cmd = command("go", *(listOf("build", "-gcflags=all=-N -l") + tagArgs(tags) + listOf("-o", binary, program)).toTypedArray())
    cmd.dir = project.root
    cmd.env = (environ() + goToolEnv(false)).toMutableList()
    val out = Buffer()
    cmd.stdout = out
    cmd.stderr = out
    try {
        cmd.run()
    } catch (e: GoError) {
        if (cmd.processState == null) {
            note("cannot run go: ${e.message}. Is Go installed and on PATH?")
            return null
        }
        go.fmt.fprint(go.os.stderr, out.string())
        note("go build failed")
        return null
    }
    return binary
}

/**
 * The source file that `--break File.kt:12` names (`Debugger.resolveBreak`): [spec] before the last `:` is a path suffix of exactly one of [sources]; a problem is a
 * [GoktException] with the JVM's message.
 */
fun resolveBreak(root: String, sources: List<String>, spec: String): Pair<String, Int> {
    val i = spec.lastIndexOf(':')
    val line = if (i < 0) null else spec.substring(i + 1).toIntOrNull()
    if (i <= 0 || line == null || line < 1) throw GoktException("--break expects File.kt:<line>, got '$spec'")
    val name = spec.substring(0, i).replace("\\", "/")
    val found = sources.filter { s ->
        val p = s.replace("\\", "/")
        p == name || p.endsWith("/$name")
    }
    if (found.isEmpty()) throw GoktException("--break $spec: no source file matches '$name' below ${join(root, "src", "main", "kotlin")}")
    if (found.size > 1) {
        throw GoktException("--break $spec: '$name' is ambiguous, give more of the path:\n" + found.joinToString("\n") { "  ${relativePath(root, it)}" })
    }
    return Pair(found[0], line)
}

/** [path] relative to [base] (`base.relativize(path)`); [path] itself when there is no relative form. */
fun relativePath(base: String, path: String): String = go.path.filepath.relResult(base, path).getOrNull() ?: path

/** The text printed after Delve started (`Debugger.attachInstructions`). */
fun attachInstructions(address: String, breakpoints: List<String>): String {
    val shown = if (breakpoints.isEmpty()) "none" else breakpoints.joinToString(", ")
    return "gokt: Delve listens on $address (program stopped at its entry; breakpoints: $shown)\n" +
        "  terminal : dlv connect $address   then: continue\n" +
        "  GoLand / IntelliJ + Go plugin : Run | Edit Configurations | Go Remote, host ${address.substringBeforeLast(":")}, port ${address.substringAfterLast(":")}\n" +
        "  VS Code  : a \"request\": \"attach\", \"mode\": \"remote\" launch configuration (docs/debugging.md)"
}

/** The `error` of a reply of Delve's JSON-RPC server, null when the call worked (`DelveReply.ok`). */
fun delveReplyError(reply: String): String? {
    val v = try {
        parseJson(reply)
    } catch (e: JsonException) {
        return "an unreadable reply: $reply"
    }
    if (v !is JsonObject) return "an unreadable reply: $reply"
    val error = v.get("error") ?: return null
    if (error is JsonNull) return null
    if (error is JsonText) return error.text
    return reply
}

/**
 * `gokt debug` after the debug build: [program] with `-N -l`, then `dlv exec <binary> --headless --api-version=2 --accept-multiclient --listen <listen> -- args` in the project,
 * the breakpoints of `--break`, the lines that say how to attach (stderr), and the wait until Delve ends. Delve's and the program's output go to stdout; an interrupt or a
 * termination request reaches Delve. The exit code is Delve's (130 when it ended on a signal), 1 for a problem before Delve listens.
 */
fun debugProgram(project: ResolvedProject, program: String?, p: ParsedCommand, tags: List<String>, lock: ProjectLock): Int {
    if (program == null) {
        note("nothing to debug: no file declares fun main")
        return 1
    }
    val binary = debugBinary(project, program, tags) ?: return 1
    lock.release() // Delve runs the binary; the debug session may be long
    val dlv = findDlv()
    if (dlv == null) {
        note(NO_DLV)
        return 1
    }
    // the program's own sources and its libraries' (`ProjectLayout.sources` of a build without the tests)
    val sources = project.mainSources + project.fixtureSources + project.testSources + project.libraries.flatMap { it.sources }
    val breaks = p.all("--break").map { resolveBreak(project.root, sources, it) }
    val listen = p.flags["--listen"] ?: DEFAULT_LISTEN
    val args = listOf("exec", binary, "--headless", "--api-version=2", "--accept-multiclient", "--listen", listen) +
        if (p.program.isEmpty()) emptyList() else listOf("--") + p.program
    val cmd = command(dlv, *args.toTypedArray())
    cmd.dir = project.root
    cmd.stdin = stdin
    val pipe = go.os.pipe()
    val reader = pipe.first!!
    val writer = pipe.second!!
    cmd.stdout = writer
    cmd.stderr = writer
    try {
        cmd.start()
    } catch (e: GoError) {
        reader.close()
        writer.close()
        note("cannot start dlv: ${e.message}")
        return 1
    }
    writer.close() // the child has its copy: the reader ends when Delve does
    val signals = Chan<Signal?>(4)
    notify(signals, interrupt!!, SIGTERM)
    go {
        for (sig in signals) cmd.process!!.signalResult(sig!!)
    }
    try {
        val lines = newScanner(reader)
        var address: String? = null
        val early = ArrayList<String>()
        while (address == null) {
            if (!lines.scan()) break
            val line = lines.text()
            early.add(line)
            val m = delveListening.findStringSubmatch(line)
            if (m.size >= 2) address = m[1]
        }
        if (address == null) {
            for (l in early) eprintln(l)
            note("dlv exited before it listened")
            endDelve(cmd)
            return 1
        }
        for (l in early) println(l)
        // what Delve and the program print from now on, while the session lives
        val copied = Chan<Boolean>(1)
        go {
            while (lines.scan()) println(lines.text())
            copied.send(true)
        }
        val problem = setBreakpoints(address, breaks)
        if (problem != null) {
            note(problem)
            endDelve(cmd)
            awaitCopy(copied)
            return 1
        }
        eprintln(attachInstructions(address, breaks.map { "${base(it.first)}:${it.second}" }))
        cmd.waitResult()
        awaitCopy(copied)
        val code = cmd.processState!!.exitCode()
        return if (code < 0) 130 else code // -1: Delve was ended by a signal
    } finally {
        stop(signals)
        reader.close()
    }
}

/**
 * Waits until the last lines of Delve and the program are printed: the copy ends when every holder of the pipe is gone, which a program that outlives Delve may delay, so at
 * most a second.
 */
private fun awaitCopy(copied: Chan<Boolean>) {
    select {
        onReceive(copied) { _ -> }
        onReceive(after(Second)) { _ -> }
    }
}

/** Ends Delve and waits for it (`DebugSession.close`). */
private fun endDelve(cmd: go.os.exec.Cmd) {
    cmd.process!!.signalResult(SIGTERM)
    cmd.waitResult()
}

/**
 * Sets [breaks] through Delve's JSON-RPC v2 API at [address] (one request at a time, one reply per line); they stay for every client that attaches later. Null when all were
 * set, else the line to print.
 */
fun setBreakpoints(address: String, breaks: List<Pair<String, Int>>): String? {
    // no connection without a breakpoint: Delve checks the user of a local connection after accepting it, and one that is closed at once is reported as another user's
    if (breaks.isEmpty()) return null
    val conn = try {
        dial("tcp", address)
    } catch (e: GoError) {
        return "cannot talk to dlv at $address: ${e.message}"
    }
    try {
        val replies = newScanner(conn)
        var id = 0
        for (b in breaks) {
            id++
            val request = "{\"method\":\"RPCServer.CreateBreakpoint\",\"params\":[{\"Breakpoint\":{\"file\":${jsonString(b.first)},\"line\":${b.second}}}],\"id\":$id}"
            try {
                conn.write(request.encodeToByteArray())
            } catch (e: GoError) {
                return "cannot talk to dlv at $address: ${e.message}"
            }
            if (!replies.scan()) return "cannot talk to dlv at $address: dlv closed the connection"
            val error = delveReplyError(replies.text())
            if (error != null) return "dlv refused the breakpoint ${b.first}:${b.second}: $error"
        }
        return null
    } finally {
        conn.close()
    }
}
