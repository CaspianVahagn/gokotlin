package gokotlin.driver

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** A failed `gokt-bind` run or lookup; [message] carries the tool's stderr when it ran. */
class BindException(message: String) : RuntimeException(message)

/**
 * Executes `gokt-bind` (spec 06-go-interop.md#flow). The binary is taken from [binary] if given, else from the
 * `GOKT_BIND` entry of [env], else the first `gokt-bind` found on the `PATH` entry of [env].
 */
class BindRunner(
    private val binary: Path? = null,
    private val env: Map<String, String> = System.getenv(),
    /** Go build tags (`-tags`, P-128): `gokt-bind` loads the packages with them, so the files that a tag selects are part of the bound API. */
    private val tags: List<String> = emptyList(),
) {
    /** The binary to execute; throws [BindException] when none can be found. */
    fun resolveBinary(): Path {
        binary?.let { return it }
        env["GOKT_BIND"]?.takeIf { it.isNotBlank() }?.let { return Path.of(it) }
        val onPath = env["PATH"].orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }
            .map { Path.of(it).resolve("gokt-bind") }
            .firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) }
        return onPath ?: throw BindException("gokt-bind not found: set GOKT_BIND or put gokt-bind on PATH")
    }

    /**
     * What the binder is, for the cache key (P-132, Q204): the SHA-256 of the binary that [resolveBinary] finds. An upgrade, a rebuild from other sources or `GOKT_BIND` pointing to another
     * binary changes it; a binary that cannot be found or read is `unresolved` (the bind that follows reports the missing binary).
     */
    fun identity(): String = try {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        Files.newInputStream(resolveBinary()).use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = input.read(buf); if (n < 0) break; digest.update(buf, 0, n) }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    } catch (e: BindException) {
        "unresolved"
    } catch (e: IOException) {
        "unresolved"
    }

    /**
     * Runs `gokt-bind -dir <moduleDir> -out <outDir> <packages...>` with [moduleDir] as working directory.
     * A non-zero exit throws [BindException] whose message is the captured stderr.
     */
    fun run(moduleDir: Path, outDir: Path, packages: List<String>) {
        val exe = resolveBinary()
        val command = listOf(exe.toString(), "-dir", moduleDir.toString(), "-out", outDir.toString()) + (if (tags.isEmpty()) emptyList() else listOf("-tags", tags.joinToString(","))) + packages
        val process = try {
            // module mode without the go.work of the repository: a project below it is not one of its workspace modules
            val pb = gokotlin.goast.ToolEnv.apply(ProcessBuilder(command).directory(moduleDir.toFile()).redirectOutput(ProcessBuilder.Redirect.DISCARD), env)
            pb.environment()["GOWORK"] = "off"
            pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
            pb.start()
        } catch (e: IOException) {
            throw BindException("cannot run $exe: ${e.message}")
        }
        val stderr = process.errorStream.bufferedReader().use { it.readText() }
        val status = process.waitFor()
        if (status != 0) throw BindException("gokt-bind exited with status $status:\n${stderr.trimEnd()}")
    }
}
