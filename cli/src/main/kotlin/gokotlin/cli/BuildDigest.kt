package gokotlin.cli

import gokotlin.driver.BindException
import gokotlin.driver.BindingCache
import gokotlin.driver.Embeds
import gokotlin.driver.LocalReplaces
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * The no-op skip of `gokt build` (P-04, option A): a digest of everything that decides the generated Go, stored below `build/gokt` after a successful build.
 * The next build with the same digest and an untouched `gen/` does nothing.
 *
 * Inputs ([parts], each is a sha256 of its own): the Kotlin sources (path and content), `go.mod`, `go.sum`, the files of the local `replace` targets ([LocalReplaces]),
 * `gokt.yaml`, the dependencies (P-145: the sources and, P-175, the resources of a `path:` library, the resolved version of a `module:` one), the files below `src/main/resources` (P-117), whether the Kotlin tests are part of the build (their files are then among the sources), the toolchain (gokt and Kotlin version, the jars it runs from, the stdlib sources are inside them), the Go version, the options that change the output (debug paths,
 * transitive binding) and the `go` environment that changes `go list` (`GOFLAGS`, `GOTOOLCHAIN`, `GOPROXY`, Q36).
 */
class BuildDigest private constructor(val parts: Map<String, String>) {
    /** One value for all [parts]. */
    val value: String = sha256(parts.entries.joinToString("\n") { "${it.key}=${it.value}" }.toByteArray())

    companion object {
        /** Bump when the set of inputs changes: an old `last-build` then never matches. */
        private const val FORMAT = 5

        /** The file below the work directory (`build/gokt`) that holds the digest of the last successful build. */
        const val FILE = "last-build"

        fun compute(
            layout: ProjectLayout, debug: Boolean, bindTransitive: Boolean,
            toolchain: String = toolchainFingerprint(), env: Map<String, String> = System.getenv(), tests: Boolean = layout.testSources.isNotEmpty(), exportCheck: Boolean = false, tags: List<String> = emptyList(), goVersion: () -> String = { goVersion(env) },
        ): BuildDigest {
            val root = layout.root
            fun fileHash(name: String): String = root.resolve(name).let { if (Files.isRegularFile(it)) sha256(Files.readAllBytes(it)) else "absent" }
            val sources = layout.appSources.joinToString("\n") { "${root.relativize(it).toString().replace('\\', '/')} ${sha256(Files.readAllBytes(it))}" }
            return BuildDigest(linkedMapOf(
                "format" to FORMAT.toString(),
                "toolchain" to sha256(toolchain.toByteArray()),
                "go" to sha256(goVersion().toByteArray()),
                // `tests`: a build with the Kotlin tests (`gokt test`) and one without are different outputs of the same sources, so each one rebuilds after the other (P-45)
                "flags" to "debug=$debug transitive=$bindTransitive tests=$tests export=$exportCheck tags=${tags.joinToString(",")}",
                "env" to sha256(BindingCache.ENV_KEYS.joinToString("\n") { "$it=${env[it].orEmpty()}" }.toByteArray()),
                "sources" to sha256(sources.toByteArray()),
                // the gokotlin libraries (P-145): their sources for a `path:` dependency, the resolved version for a `module:` one (the module cache holds one content per version, so the name stands for its files)
                "dependencies" to sha256(layout.libraries.joinToString("\n") { dependencyLine(it) }.toByteArray()),
                // the files `@GoEmbed` embeds (P-117): a changed, added or removed resource changes the program
                "resources" to treeDigest(root.resolve(Embeds.DIR)),
                "go.mod" to fileHash("go.mod"),
                "go.sum" to fileHash("go.sum"),
                "gokt.yaml" to fileHash("gokt.yaml"),
                "replaces" to LocalReplaces.digest(root),
            ))
        }

        /** `<name>` for a module dependency; for a `path:` one the name and the path and hash of every source, `go.mod`, `gokt.yaml` and the files below `src/main/resources` of its project. */
        private fun dependencyLine(lib: Library): String {
            if (!lib.isPath) return lib.name
            fun hash(f: Path) = if (Files.isRegularFile(f)) sha256(Files.readAllBytes(f)) else "absent"
            val files = lib.sources.joinToString(",") { "${lib.sourceDir.relativize(it).toString().replace('\\', '/')}:${sha256(Files.readAllBytes(it))}" }
            // its resources (P-175): the files its `@GoEmbed` declarations embed are copied into the project's gen/
            return "${lib.name} go.mod=${hash(lib.dir.resolve("go.mod"))} gokt.yaml=${hash(lib.dir.resolve("gokt.yaml"))} resources=${treeDigest(lib.resourcesDir)} $files"
        }

        private fun goVersion(env: Map<String, String>): String = try { BindingCache.goToolchainVersion(env) } catch (e: BindException) { "go unavailable" }

        /**
         * The version of gokt and Kotlin and name, size and modification time of every jar (every file below a class directory) of the class path: a rebuilt compiler or stdlib
         * changes the output while the version number stays. Names, not paths: the same toolchain in another place has the same fingerprint.
         */
        fun toolchainFingerprint(classPath: String = System.getProperty("java.class.path").orEmpty()): String {
            val entries = classPath.split(java.io.File.pathSeparator).filter { it.isNotBlank() }.map { Path.of(it) }.flatMap { p ->
                when {
                    Files.isRegularFile(p) -> listOf("${p.fileName} ${Files.size(p)} ${Files.getLastModifiedTime(p).toMillis()}")
                    Files.isDirectory(p) -> Files.walk(p).use { s -> s.filter { Files.isRegularFile(it) }.map { "${p.fileName}/${p.relativize(it)} ${Files.size(it)} ${Files.getLastModifiedTime(it).toMillis()}" }.toList() }
                    else -> emptyList()
                }
            }.sorted()
            return "${BuildInfo.version} ${BuildInfo.kotlin}\n" + entries.joinToString("\n")
        }

        /** sha256 over the relative paths and contents of every file below [dir] (sorted), `absent` when there is none: it notices a deleted, added or edited generated file. */
        fun treeDigest(dir: Path): String {
            if (!Files.isDirectory(dir)) return "absent"
            val lines = Files.walk(dir).use { s -> s.filter { Files.isRegularFile(it) }.map { "${dir.relativize(it).toString().replace('\\', '/')} ${sha256(Files.readAllBytes(it))}" }.sorted().toList() }
            return sha256(lines.joinToString("\n").toByteArray())
        }

        /** True when [work] holds the digest of the last successful build, it equals [digest], and [gen] is as that build left it. */
        fun upToDate(work: Path, digest: BuildDigest, gen: Path): Boolean {
            val stored = read(work) ?: return false
            return stored["inputs"] == digest.value && stored["gen"] == treeDigest(gen)
        }

        /** Records [digest] and the current content of [gen] as the last successful build. */
        fun store(work: Path, digest: BuildDigest, gen: Path) {
            Files.createDirectories(work)
            Files.writeString(work.resolve(FILE), "inputs ${digest.value}\ngen ${treeDigest(gen)}\n")
        }

        /** Forgets the last build: the next one runs. */
        fun forget(work: Path) { Files.deleteIfExists(work.resolve(FILE)) }

        private fun read(work: Path): Map<String, String>? {
            val file = work.resolve(FILE)
            if (!Files.isRegularFile(file)) return null
            return Files.readAllLines(file).mapNotNull { l -> l.split(' ', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        }

        private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
