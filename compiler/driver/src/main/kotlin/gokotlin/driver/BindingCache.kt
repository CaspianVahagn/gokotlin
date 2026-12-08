package gokotlin.driver

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Per-package cache of `gokt-bind` JSON (spec 06-go-interop.md#flow). Entry `cacheRoot/<key>/<pkg>.json`, where the key is
 * sha256 over schema version, Go version, import path, sha256(go.mod), the digest of the files of the local `replace` targets of
 * go.mod ([LocalReplaces], P-04: an edit of a replaced module does not touch go.mod) and the values of the `go` environment that change what `go list` finds
 * ([ENV_KEYS], Q36) and the Go build [tags] (P-128: the API of a package can differ per tag). go.sum is not part of the key (ADR-0036): the `go list` of a bind writes it, so a key over it would miss on every build after the first.
 * Misses are bound into a temp dir under [cacheRoot] and moved into place only after every expected file exists,
 * so a failed bind leaves no entry behind.
 */
class BindingCache(
    private val cacheRoot: Path,
    private val runner: BindRunner,
    private val goVersion: () -> String,
    private val schemaVersion: Int = SCHEMA_VERSION,
    private val log: (String) -> Unit = { System.err.println(it) },
    /** The process environment that the key reads [ENV_KEYS] from. */
    private val env: Map<String, String> = System.getenv(),
    /** The Go build tags the binder loads the packages with (sorted, distinct): part of the cache key (P-128). */
    private val tags: List<String> = emptyList(),
) {
    companion object {
        /** gokt-bind JSON schema version (spec 06, "Bind JSON schema v1"); a bump invalidates every entry. */
        const val SCHEMA_VERSION = 1

        /** What `gokt-bind` records (not the shape): bump it when the data of a package changes, so that a cache entry of an older `gokt-bind` is not read (2: interface `implements`, Q168; 3: the stub set of a binding includes the transitive packages, P-19; 4: `implementedBy` of interfaces, P-66; 5: structs in `implementedBy`, P-75; 6: `iter.Seq` / `iter.Seq2` as `Sequence` in the stubs, P-80; 7: `pkgName` of a named type reference, P-103; 8: non-null results of fluent methods and `New*` constructors, P-111; 9: non-null single `*T` results by signature, P-127). */
        const val DATA_REVISION = 9

        /** The environment variables that change the resolution of `go list` (Q36); `GOWORK` is forced off by the callers. */
        val ENV_KEYS = listOf("GOFLAGS", "GOTOOLCHAIN", "GOPROXY")

        /** `go env GOVERSION` of the `go` on PATH, e.g. `go1.27.2`. */
        fun goToolchainVersion(env: Map<String, String>? = null): String {
            val process = try {
                gokotlin.goast.ToolEnv.apply(ProcessBuilder("go", "env", "GOVERSION").redirectErrorStream(true), env).start()
            } catch (e: java.io.IOException) {
                throw BindException("cannot run go env GOVERSION: ${e.message}")
            }
            val out = process.inputStream.bufferedReader().use { it.readText() }.trim()
            if (process.waitFor() != 0) throw BindException("go env GOVERSION failed: $out")
            return out
        }

        /** Output file name gokt-bind uses for [pkg]: `net/http` -> `net_http.json`. */
        fun jsonFileName(pkg: String): String = pkg.replace('/', '_') + ".json"
    }

    private class Entry(val pkg: String, val dir: Path) {
        val file: Path get() = dir.resolve(jsonFileName(pkg))
    }

    /**
     * Returns the bind JSON file for each of [packages] (import paths) of the module in [moduleDir], binding only the
     * packages without an entry. Result is sorted by file name. Logs `bind cache hit|miss <pkg>` per package.
     */
    fun bind(moduleDir: Path, packages: List<String>): List<Path> {
        val goMod = moduleDir.resolve("go.mod")
        if (!Files.isRegularFile(goMod)) throw BindException("no go.mod in $moduleDir")
        val goVer = goVersion()
        val modHash = sha256(Files.readAllBytes(goMod))

        val environment = ENV_KEYS.joinToString("\n") { "$it=${env[it].orEmpty()}" }
        val replaces = LocalReplaces.digest(moduleDir)
        val entries = packages.distinct().map { pkg ->
            Entry(pkg, cacheRoot.resolve(key(goVer, pkg, modHash, replaces, environment)))
        }
        val misses = entries.filter { e ->
            val hit = Files.isRegularFile(e.file)
            log("bind cache ${if (hit) "hit" else "miss"} ${e.pkg}")
            !hit
        }
        if (misses.isNotEmpty()) store(moduleDir, misses)
        return entries.map { it.file }.sortedBy { it.fileName.toString() }
    }

    private fun store(moduleDir: Path, misses: List<Entry>) {
        Files.createDirectories(cacheRoot)
        val tmp = Files.createTempDirectory(cacheRoot, "tmp-")
        try {
            runner.run(moduleDir, tmp, misses.map { it.pkg })
            val produced = misses.map { tmp.resolve(jsonFileName(it.pkg)) }
            produced.firstOrNull { !Files.isRegularFile(it) }?.let {
                throw BindException("gokt-bind did not write ${it.fileName}")
            }
            for ((entry, src) in misses.zip(produced)) {
                Files.createDirectories(entry.dir)
                Files.move(src, entry.file, StandardCopyOption.ATOMIC_MOVE)
            }
        } finally {
            tmp.toFile().deleteRecursively()
        }
    }

    private fun key(goVer: String, pkg: String, modHash: String, replaces: String, environment: String): String =
        sha256("schema=$schemaVersion\ndata=$DATA_REVISION\ngo=$goVer\npkg=$pkg\ngomod=$modHash\nreplaces=$replaces\ntags=${tags.joinToString(",")}\n$environment\n".toByteArray(StandardCharsets.UTF_8))

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
