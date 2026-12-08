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
 * ([ENV_KEYS], Q36), the Go build [tags] (P-128: the API of a package can differ per tag) and the identity of the `gokt-bind` binary ([BindRunner.identity], P-132, Q204: an upgrade of the binder
 * does not reuse the stubs of the old one). go.sum is not part of the key (ADR-0036): the `go list` of a bind writes it, so a key over it would miss on every build after the first.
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
    /** Identifies the `gokt-bind` that binds (the digest of its binary, P-132): part of the key, so stubs of another version are not read. */
    private val binderIdentity: () -> String = runner::identity,
) {
    companion object {
        /** gokt-bind JSON schema version (spec 06, "Bind JSON schema v1"); a bump invalidates every entry. */
        const val SCHEMA_VERSION = 1

        /** What `gokt-bind` records (not the shape): bump it when the data of a package changes, so that a cache entry of an older `gokt-bind` is not read (2: interface `implements`, Q168; 3: the stub set of a binding includes the transitive packages, P-19; 4: `implementedBy` of interfaces, P-66; 5: structs in `implementedBy`, P-75; 6: `iter.Seq` / `iter.Seq2` as `Sequence` in the stubs, P-80; 7: `pkgName` of a named type reference, P-103; 8: non-null results of fluent methods and `New*` constructors, P-111; 9: non-null single `*T` results by signature, P-127; 10: untyped integer constants typed by the use in their package and `Err() error` as a value, P-131; 11: struct elements by value of a receive-only channel, `RecvValChan`, P-137; 12: non-null channel results and receive-only channel fields, P-140). */
        const val DATA_REVISION = 12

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
        val binder = binderIdentity()
        val entries = packages.distinct().map { pkg ->
            Entry(pkg, cacheRoot.resolve(key(goVer, pkg, modHash, replaces, environment, binder)))
        }
        val misses = entries.filter { e ->
            val hit = Files.isRegularFile(e.file)
            log("bind cache ${if (hit) "hit" else "miss"} ${e.pkg}")
            !hit
        }
        if (misses.isNotEmpty()) {
            store(moduleDir, misses)
            // P-132 (Q422): `go list -mod=mod` of the bind can rewrite go.mod (a `require` that was not pinned); the key of the next build is over the new file, so the entries are also kept under it
            val after = sha256(Files.readAllBytes(goMod))
            if (after != modHash) {
                log("go.mod was rewritten by the Go tool while binding (an unpinned require or a missing go directive): review and commit the change")
                for (e in misses) {
                    val again = Entry(e.pkg, cacheRoot.resolve(key(goVer, e.pkg, after, LocalReplaces.digest(moduleDir), environment, binder)))
                    if (!Files.isRegularFile(again.file)) {
                        Files.createDirectories(again.dir)
                        Files.copy(e.file, again.file, StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
        }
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

    private fun key(goVer: String, pkg: String, modHash: String, replaces: String, environment: String, binder: String): String =
        sha256("schema=$schemaVersion\ndata=$DATA_REVISION\nbinder=$binder\ngo=$goVer\npkg=$pkg\ngomod=$modHash\nreplaces=$replaces\ntags=${tags.joinToString(",")}\n$environment\n".toByteArray(StandardCharsets.UTF_8))

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
