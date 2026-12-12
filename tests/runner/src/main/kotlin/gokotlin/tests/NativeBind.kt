package gokotlin.tests

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

/**
 * P-260: the Go binding stubs of the golden and debug cases (S5-07), from the native `gokt` of this checkout (`GOKT_NATIVE`, the Gradle task `nativeGokt`), the only binder
 * since the JVM's `GoBindings` went: its hidden `bind-stubs` per case, in the scratch module `<work>/module` (an empty `go.mod`: the cases are offline and bind the standard
 * library only), with the cache `<work>/cache` and the bind module [bindDir] of the checkout. The stubs of a case go to `<work>/bindings/<case>`. The extension sources come
 * from the runner's class path (`gokotlin-ext/` of the frontend bridge), as a build takes them from the toolchain's jars.
 */
class NativeBind(private val native: Path, private val bindDir: Path, private val work: Path) {
    /** One case at a time: the cases share the scratch module, the cache and the `gokt-bind` built into [work], as the JVM binder serialized them. */
    private val lock = Any()

    /** Bind the packages that the API of the imported ones names, one level deep (P-19), unless `GOKT_BIND_TRANSITIVE=0`: the default of a build. */
    private val transitive = System.getenv("GOKT_BIND_TRANSITIVE") != "0"

    /** The stub files of [sources] (the Go packages' stubs, then the extension sources); empty when they name no Go package. A binding failure throws with the message. */
    fun stubsFor(case: String, sources: List<Path>): List<Path> = synchronized(lock) {
        val module = Files.createDirectories(work.resolve("module"))
        val goMod = module.resolve("go.mod")
        if (!Files.isRegularFile(goMod) || Files.readString(goMod) != LOOSE_MODULE) Files.writeString(goMod, LOOSE_MODULE)
        val args = listOf(native.toString(), "--plain", "bind-stubs", "--dir", module.toString(), "--out", work.resolve("bindings").resolve(case).toString(),
            "--cache", work.resolve("cache").toString(), "--work", work.toString(), "--classpath", extClasspath()) +
            (if (transitive) listOf("--transitive") else emptyList()) + sources.map { it.toAbsolutePath().toString() }
        val pb = ProcessBuilder(args)
        pb.environment().remove("GOKT_BIND")
        pb.environment()["GOKT_BIND_DIR"] = bindDir.toString()
        val p = pb.start()
        p.outputStream.close()
        val err = CompletableFuture.supplyAsync { p.errorStream.readAllBytes().toString(Charsets.UTF_8) }
        val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
        val code = p.waitFor()
        check(code == 0) { "gokt bind-stubs failed (exit $code): ${err.get().trim()}" }
        out.lines().filter { it.isNotEmpty() }.map { Path.of(it) }
    }

    companion object {
        /** The scratch module of loose sources (the native `gokt`'s `LOOSE_MODULE`). */
        const val LOOSE_MODULE = "module goldencase\n\ngo 1.26\n"

        /** The native `gokt` of `GOKT_NATIVE`; null when it is not set (a runner whose cases call no Go needs none). */
        fun fromEnvironment(bindDir: Path, work: Path): NativeBind? =
            System.getenv("GOKT_NATIVE")?.takeIf { it.isNotBlank() }?.let { NativeBind(Path.of(it), bindDir, work) }

        /** The class path entry that holds `gokotlin-ext/` (the frontend-bridge jar, or its resource directory in a Gradle run); empty when there is none. */
        private fun extClasspath(): String {
            val url = NativeBind::class.java.classLoader.getResource("gokotlin-ext/index.txt") ?: return ""
            return when (url.protocol) {
                "jar" -> Path.of(java.net.URI(url.path.substringBefore("!/"))).toString()
                else -> Path.of(url.toURI()).parent.parent.toString()
            }
        }
    }
}
