package gokotlin.driver

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * Writes generated trees (`gen/`, `build/gokt/bindings`, `build/gokt/stdlib`) so that a file whose bytes did not change keeps its modification time (P-188): these directories
 * are source roots of the IDE, and a rewritten file, even with the same content, makes IntelliJ index it again. A tree is brought to its new content file by file ([write])
 * and the files that are no longer generated are removed afterwards ([prune]); it is never deleted and created again.
 *
 * This file is compiled into `compiler/driver` and, as a plain source copy, into `gradle-plugin` (which cannot depend on the driver): keep it free of other dependencies and
 * of JDK APIs newer than 17.
 */
object OutputFiles {
    /** Writes [bytes] to [target] (its directories created) unless it is a regular file that holds exactly these bytes; true when it wrote. */
    fun write(target: Path, bytes: ByteArray): Boolean {
        if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && Files.size(target) == bytes.size.toLong() && Files.readAllBytes(target).contentEquals(bytes)) return false
        target.parent?.let(::directory)
        if (Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) deleteTree(target)
        else Files.deleteIfExists(target) // a symbolic link is replaced, not written through
        Files.write(target, bytes)
        return true
    }

    /** Creates [dir]; a file of the old tree where it needs a directory (a resource `assets` that became a directory `assets/`) is removed first. */
    private fun directory(dir: Path) {
        var p: Path? = dir
        while (p != null && !Files.isDirectory(p)) {
            if (Files.exists(p, LinkOption.NOFOLLOW_LINKS)) { Files.delete(p); break }
            p = p.parent
        }
        Files.createDirectories(dir)
    }

    /** [write] of [text] in UTF-8. */
    fun write(target: Path, text: String): Boolean = write(target, text.toByteArray(Charsets.UTF_8))

    /** [write] of the bytes of [source]. */
    fun copy(source: Path, target: Path): Boolean = write(target, Files.readAllBytes(source))

    /**
     * Removes every file below [root] that is not in [keep] (absolute or relative to the working directory, compared normalized), then the directories that became empty,
     * bottom up; [root] itself too when it is empty and [removeEmptyRoot]. Nothing happens when [root] is no directory. Symbolic links are removed as files, never followed.
     */
    fun prune(root: Path, keep: Collection<Path>, removeEmptyRoot: Boolean = false) {
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return
        val kept = keep.mapTo(HashSet()) { it.toAbsolutePath().normalize() }
        val base = root.toAbsolutePath().normalize()
        val all = Files.walk(base).use { s -> s.sorted(Comparator.reverseOrder()).toList() } // children before their directory
        for (p in all) {
            if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) {
                if (p == base && !removeEmptyRoot) continue
                val empty = Files.list(p).use { !it.findAny().isPresent }
                if (empty) Files.delete(p)
            } else if (p !in kept) {
                Files.delete(p)
            }
        }
    }

    private fun deleteTree(dir: Path) {
        Files.walk(dir).use { s -> s.sorted(Comparator.reverseOrder()).toList() }.forEach { Files.delete(it) }
    }
}
