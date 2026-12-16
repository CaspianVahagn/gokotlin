import go.bufio.newReader
import go.io.readFull
import go.net.dial
import go.os.getenv
import go.os.remove
import go.os.stderr
import go.os.stdout
import go.os.unsetenv

/**
 * P-252c (ADR-0033 amendment "P-252", implemented P-252c): the JVM front ends (`gokt-jvm`, the Gradle plugin, the e2e runner, the cli tests) run every command through this
 * `gokt` and compile its requests themselves: in their own JVM, or in the warm compiler process of the Gradle daemon. They listen on a loopback port and start `gokt` with
 *
 * - `GOKT_COMPILE_SERVER=127.0.0.1:<port>` and `GOKT_COMPILE_TOKEN=<secret>`: where a compile request goes instead of `java ... gokotlin.cli.CompileMain`;
 * - `GOKT_COMPILE_TOOLCHAIN=<version>` and `GOKT_COMPILE_CLASSPATH=<jars>`: the toolchain that compiles (its request format, its digest, its extension sources). The
 *   project's pinned version does not choose it: the front end is the compiler.
 *
 * One connection per request. This `gokt` sends `gokt-compile 1 <token> <request file>` (one line); the front end answers with frames `out <n>` / `err <n>` (a line, then
 * `n` bytes of the compiler's stdout or stderr, written here as they come, so the output of the compile and of this process stay in one order) and ends with `exit <code>`.
 * The variables are taken out of this process' environment when it starts ([fromEnvironment]): the Go tools and the programs it runs do not see the secret.
 */
class CompileServer(val address: String?, val token: String?, val version: String, val classpath: String) {
    companion object {
        /** The version of the exchange (the second word of the request line); the front end refuses another one. */
        const val PROTOCOL = 1

        private val names = listOf("GOKT_COMPILE_SERVER", "GOKT_COMPILE_TOKEN", "GOKT_COMPILE_TOOLCHAIN", "GOKT_COMPILE_CLASSPATH")

        /**
         * The front end's toolchain and server, or null when `gokt` runs on its own; the variables are removed either way. P-254: the Gradle plugin names its toolchain
         * (`GOKT_COMPILE_TOOLCHAIN`, `GOKT_COMPILE_CLASSPATH`) without a server: the compiles go to the compiler daemon of that toolchain ([compileViaDaemon]). The toolchain
         * without the other, or a server without its token (or the reverse), is a [GoktException] (exit 2).
         */
        fun fromEnvironment(): CompileServer? {
            val values = names.map { getenv(it) }
            for (n in names) unsetenv(n)
            if (values.all { it.isEmpty() }) return null
            val missing = names.filterIndexed { i, _ -> values[i].isEmpty() && (i >= 2 || values[0].isNotEmpty() || values[1].isNotEmpty()) }
            if (missing.isNotEmpty()) throw GoktException("the compiler of the front end is named incompletely: ${missing.joinToString(", ")} not set", 2)
            val address = values[0].ifEmpty { null }
            return CompileServer(address, if (address == null) null else values[1], normalizeVersion(values[2]), values[3])
        }
    }
}

/** The response file of [project] read after the front end compiled: the exit code and the response (null when the compile failed); the same as [compileViaJvm]. */
fun readResponse(file: String, code: Int): Pair<Int, CompileResponse?> {
    if (code != 0) return Pair(code, null)
    val answer = try {
        parseCompileResponse(readText(file))
    } catch (e: JsonException) {
        note("the compiler's response $file cannot be read: ${e.message}")
        return Pair(2, null)
    } catch (e: GoError) {
        note("the compiler wrote no response ($file): ${e.message}")
        return Pair(2, null)
    }
    return Pair(answer.exit, answer)
}

/**
 * Compiles [project] through the front end's server at [address] (with its [token]): writes the request, sends it, copies the compiler's output frames to this process' stdout and stderr, and reads the
 * response. The exit code of the compile and the response (null when the compile failed); 2 with one line when the front end cannot be reached or ends the exchange early.
 */
fun compileViaServer(address: String, token: String, project: ResolvedProject, options: CompileOptions): Pair<Int, CompileResponse?> {
    val request = requestFile(project)
    val response = responseFile(project)
    writeText(request, compileRequestJson(project, options))
    if (exists(response)) remove(response)
    val conn = try {
        dial("tcp", address)
    } catch (e: GoError) {
        note("cannot reach the compiler of the front end at $address: ${e.message}")
        return Pair(2, null)
    }
    try {
        conn.write("gokt-compile ${CompileServer.PROTOCOL} $token $request\n".encodeToByteArray())
        val reader = newReader(conn)
        while (true) {
            val frame = reader.readString('\n'.code.toUByte())
            // a frame without its newline is what came before `io.EOF` (P-341): the front end ended the connection in the middle of it
            if (!frame.endsWith('\n')) {
                note("the compiler of the front end ended the request early")
                return Pair(2, null)
            }
            val line = frame.trimEnd()
            val kind = line.substringBefore(" ")
            val value = line.substringAfter(" ", "")
            if (kind == "exit") return readResponse(response, value.toIntOrNull() ?: 2)
            if (kind != "out" && kind != "err") {
                note("the compiler of the front end answered '$line'")
                return Pair(2, null)
            }
            val n = value.toIntOrNull()
            if (n == null || n < 0) {
                note("the compiler of the front end answered '$line'")
                return Pair(2, null)
            }
            val bytes = ByteArray(n)
            readFull(reader, bytes)
            if (kind == "out") stdout.write(bytes) else stderr.write(bytes)
        }
    } catch (e: GoError) {
        note("the compiler of the front end ended the request early: ${e.message}")
        return Pair(2, null)
    } finally {
        conn.close()
    }
}
