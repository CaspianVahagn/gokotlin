package gokotlin.driver

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * The local `replace` targets of a `go.mod` (`replace x => ./dir`, `=> ../dir`, an absolute directory) and a digest of their files (P-04, Q36).
 *
 * An edit of a replaced module does not change `go.mod`, yet it changes what `go list` reports and what the generated code links against, so every cache that
 * is keyed on `go.mod` (the binding cache, the build digest of `gokt build`, the inputs of the Gradle tasks) adds this digest.
 *
 * This file is compiled into `compiler/driver` and, as a plain source copy, into `gradle-plugin` (which cannot depend on the driver): keep it free of other dependencies and
 * of JDK APIs newer than 17.
 */
object LocalReplaces {
    /** The targets of the local replaces of [moduleDir]`/go.mod` exactly as written (`../rt`), sorted and distinct; none when there is no `go.mod`. */
    fun targets(moduleDir: Path): List<String> {
        val goMod = moduleDir.resolve("go.mod")
        if (!Files.isRegularFile(goMod)) return emptyList()
        val found = java.util.TreeSet<String>()
        var inBlock = false
        for (raw in Files.readAllLines(goMod)) {
            var line = raw.substringBefore("//").trim()
            if (line.isEmpty()) continue
            if (inBlock) {
                if (line == ")") { inBlock = false; continue }
            } else if (line == "replace (" || line == "replace(") {
                inBlock = true; continue
            } else if (line.startsWith("replace ") || line.startsWith("replace\t")) {
                line = line.removePrefix("replace").trim()
            } else {
                continue
            }
            val arrow = line.indexOf("=>")
            if (arrow < 0) continue
            val right = line.substring(arrow + 2).trim().split(Regex("\\s+")).firstOrNull()?.trim('"', '`').orEmpty()
            if (isLocal(right)) found += right
        }
        return found.toList()
    }

    private fun isLocal(path: String) = path == "." || path == ".." || path.startsWith("./") || path.startsWith("../") || path.startsWith("/")

    /**
     * sha256 (hex) over the targets of [moduleDir] and every file below each of them (relative path and content, in sorted order; `.git` directories and the `gen/` and
     * `build/` of [moduleDir] itself are skipped, a replace of `..` would contain them). A target is named as written in `go.mod`, not by its absolute path: the digest
     * is the same in another checkout. A missing target is part of the digest as such.
     */
    fun digest(moduleDir: Path): String {
        val md = MessageDigest.getInstance("SHA-256")
        val base = moduleDir.toAbsolutePath().normalize()
        val skipped = listOf(base.resolve("gen"), base.resolve("build"))
        for (target in targets(moduleDir)) {
            md.update("replace $target\n".toByteArray())
            val dir = base.resolve(target).normalize()
            if (!Files.exists(dir)) { md.update("missing\n".toByteArray()); continue }
            val files = Files.walk(dir).use { s ->
                s.filter { p -> Files.isRegularFile(p) && p.none { it.toString() == ".git" } && skipped.none { p.startsWith(it) } }
                    .map { dir.relativize(it).toString().replace('\\', '/') }.sorted().toList()
            }
            for (rel in files) md.update("$rel ${sha256(Files.readAllBytes(dir.resolve(rel)))}\n".toByteArray())
        }
        return hex(md.digest())
    }

    private fun sha256(bytes: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
}
