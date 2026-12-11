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
 *
 * P-183 (GK-042): a package that [closureKeys] describes is keyed by the Go modules of its import closure instead of the bytes of `go.mod` and the replace digest:
 * the bind JSON of a package is a function of the package and the packages it imports, so two projects whose `go.mod` differ (another module line, other
 * requirements) but select the same versions for that closure share the entry. Such keys are what lets the projects of one workspace share a cache directory.
 * A package without a closure key (none given, `go list` failed, a vendor directory, ...) keeps the key above.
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
    /**
     * P-183: for the packages it can describe, a digest of the Go modules (path, version, replacement; a local replacement by the content of its directory) of the
     * package's import closure in the module that is bound ([GoBindings.closureKeys]). Packages it leaves out, or all of them when null, are keyed by `go.mod`.
     */
    private val closureKeys: ((List<String>) -> Map<String, String>)? = null,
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

    /** [shared]: the key is a closure key (P-183), which other projects may read. */
    private class Entry(val pkg: String, val dir: Path, val shared: Boolean = false) {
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
        val binder = binderIdentity()
        val wanted = packages.distinct()
        val entries = entries(moduleDir, wanted, modHash, goVer, environment, binder)
        val misses = entries.filter { e ->
            val hit = Files.isRegularFile(e.file)
            log("bind cache ${if (hit) "hit" else "miss"} ${e.pkg}")
            !hit
        }
        val files = LinkedHashMap<String, Path>()
        for (e in entries) files[e.pkg] = e.file
        if (misses.isNotEmpty()) store(moduleDir, misses) { produced ->
            val after = sha256(Files.readAllBytes(goMod))
            if (after == modHash) {
                for ((e, src) in misses.zip(produced)) publish(src, e.file, move = true)
                return@store
            }
            // P-132 (Q422): `go list -mod=mod` of the bind can rewrite go.mod (a `require` that was not pinned); the key of the next build is over the new file, so the entries are also kept under it
            log("go.mod was rewritten by the Go tool while binding (an unpinned require or a missing go directive): review and commit the change")
            val again = entries(moduleDir, misses.map { it.pkg }, after, goVer, environment, binder)
            for ((i, src) in produced.withIndex()) {
                val before = misses[i]
                val now = again[i].file
                // P-183: a closure key (shared with other projects) holds only what was bound with that closure: when the rewrite moved a module of the closure, the
                // JSON describes the new versions and is stored under their key alone. A key over go.mod bytes keeps the old behaviour (stored under both).
                if (!before.shared || now == before.file) publish(src, before.file, move = false)
                publish(src, now, move = false)
                files[before.pkg] = now
            }
        }
        return files.values.sortedBy { it.fileName.toString() }
    }

    /** The entry of each of [packages] (in order): its closure key when [closureKeys] has one, else the key over `go.mod` ([modHash]) and the local replace targets. */
    private fun entries(moduleDir: Path, packages: List<String>, modHash: String, goVer: String, environment: String, binder: String): List<Entry> {
        val closures = try { closureKeys?.invoke(packages).orEmpty() } catch (e: Exception) { emptyMap() }
        val replaces by lazy(LazyThreadSafetyMode.NONE) { LocalReplaces.digest(moduleDir) }
        return packages.map { pkg ->
            val closure = closures[pkg]
            if (closure != null) Entry(pkg, cacheRoot.resolve(closureKey(goVer, pkg, closure, environment, binder)), shared = true)
            else Entry(pkg, cacheRoot.resolve(key(goVer, pkg, modHash, replaces, environment, binder)))
        }
    }

    /** Runs the binder for [misses] into a temp dir below [cacheRoot] and hands the produced files (in the order of [misses]) to [place]; the temp dir is removed afterwards. */
    private fun store(moduleDir: Path, misses: List<Entry>, place: (List<Path>) -> Unit) {
        Files.createDirectories(cacheRoot)
        val tmp = Files.createTempDirectory(cacheRoot, "tmp-")
        try {
            runner.run(moduleDir, tmp, misses.map { it.pkg })
            val produced = misses.map { tmp.resolve(jsonFileName(it.pkg)) }
            produced.firstOrNull { !Files.isRegularFile(it) }?.let {
                throw BindException("gokt-bind did not write ${it.fileName}")
            }
            place(produced)
        } finally {
            tmp.toFile().deleteRecursively()
        }
    }

    /**
     * Puts [src] at [dst] in one step, so that a reader (another build that shares the directory, P-183) sees the whole file or none: moved, or copied to a temp file
     * next to [dst] first. An entry that exists already stays (same key, same content).
     */
    private fun publish(src: Path, dst: Path, move: Boolean) {
        if (Files.isRegularFile(dst)) return
        Files.createDirectories(dst.parent)
        if (move) {
            Files.move(src, dst, StandardCopyOption.ATOMIC_MOVE)
            return
        }
        val tmp = Files.createTempFile(dst.parent, "tmp-", ".json")
        try {
            Files.copy(src, tmp, StandardCopyOption.REPLACE_EXISTING)
            Files.move(tmp, dst, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    /** The key of [pkg] by its import closure ([closure], P-183): no `go.mod` bytes and no replace targets as written, so it does not depend on the project. */
    private fun closureKey(goVer: String, pkg: String, closure: String, environment: String, binder: String): String =
        sha256("schema=$schemaVersion\ndata=$DATA_REVISION\nbinder=$binder\ngo=$goVer\npkg=$pkg\nclosure=$closure\ntags=${tags.joinToString(",")}\n$environment\n".toByteArray(StandardCharsets.UTF_8))

    private fun key(goVer: String, pkg: String, modHash: String, replaces: String, environment: String, binder: String): String =
        sha256("schema=$schemaVersion\ndata=$DATA_REVISION\nbinder=$binder\ngo=$goVer\npkg=$pkg\ngomod=$modHash\nreplaces=$replaces\ntags=${tags.joinToString(",")}\n$environment\n".toByteArray(StandardCharsets.UTF_8))

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
