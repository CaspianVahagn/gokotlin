package gokotlin.intellij

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * P-683: where the plugin looks for gokotlin directories: not in [excluded] directories (those the modules of the project exclude, and their resource roots: a `gokt.yaml` there is
 * data) nor in ones whose name is [ignored] (the IDE's list of ignored files), besides [GoktDirectoryScan.skippedNames] and Git worktrees.
 */
class GoktScanRules(val excluded: Set<Path> = emptySet(), val ignored: (String) -> Boolean = { false })

/** P-683: the search for gokotlin directories (`gokt.yaml` next to `go.mod`) on the disk, free of the IDE (GoktDirectoryScanTest). It reads directories and one small `.git` file, runs nothing. */
object GoktDirectoryScan {
    /** Output, dependency and tool directories; hidden directories are searched otherwise (`.genki/`). */
    val skippedNames = setOf(
        "build", "gen", "out", "target", "dist", "bin", "obj", "node_modules", "vendor", "Pods", "venv", "__pycache__",
        ".git", ".hg", ".svn", ".jj", ".gradle", ".idea", ".kotlin", ".venv", ".tox", ".cache", ".terraform", ".direnv", ".next", ".nuxt",
    )

    /** The search ends here on a huge project; it goes level by level, so what lies near the root is found first. */
    const val MAX_DEPTH = 8
    const val MAX_ENTRIES = 200_000
    const val MAX_FOUND = 20

    /** [complete] false: a limit ended the search. */
    class Result(val found: List<Path>, val complete: Boolean, val entries: Int)

    fun isGoktDirectory(dir: Path): Boolean = Files.isRegularFile(dir.resolve("gokt.yaml")) && Files.isRegularFile(dir.resolve("go.mod"))

    /**
     * The gokotlin directories at or below [start], a directory of the project [base]; sorted by depth, then by name. Symbolic links are not followed (they could lead out of the
     * project or in circles). [checkCanceled] is called for each directory.
     */
    fun find(base: Path, rules: GoktScanRules, start: Path = base, maxEntries: Int = MAX_ENTRIES, checkCanceled: () -> Unit = {}): Result {
        if (!accepts(base, start, rules) || !Files.isDirectory(start)) return Result(emptyList(), true, 0)
        val found = ArrayList<Path>()
        var entries = 0
        var level = listOf(start)
        var depth = base.relativize(start).let { if (it.toString().isEmpty()) 0 else it.nameCount }
        while (level.isNotEmpty()) {
            val next = ArrayList<Path>()
            for (dir in level) {
                checkCanceled()
                if (isGoktDirectory(dir)) {
                    found.add(dir)
                    if (found.size == MAX_FOUND) return Result(found, false, entries)
                }
                val below = subdirectories(dir, maxEntries - entries)
                entries += below.second
                if (entries >= maxEntries) return Result(found, false, entries)
                below.first.filterTo(next) { enters(it, rules) }
            }
            if (++depth > MAX_DEPTH && next.isNotEmpty()) return Result(found, false, entries)
            level = next
        }
        return Result(found, true, entries)
    }

    /** Whether the search of [base] would come to [dir]: no directory between them is skipped. [base] itself always is searched (the user opened it). */
    fun accepts(base: Path, dir: Path, rules: GoktScanRules): Boolean {
        if (!dir.startsWith(base)) return false
        return generateSequence(dir) { it.parent }.takeWhile { it != base }.all { enters(it, rules) }
    }

    private fun enters(dir: Path, rules: GoktScanRules): Boolean {
        val name = dir.fileName?.toString() ?: return false
        return name !in skippedNames && dir !in rules.excluded && !rules.ignored(name) && !isWorktree(dir)
    }

    /** A linked Git worktree (`git worktree add`): another checkout of a repository, often of this one. Its `.git` is a file naming `<repository>/.git/worktrees/<name>`; a submodule's names `modules/`. */
    fun isWorktree(dir: Path): Boolean {
        val git = dir.resolve(".git")
        if (!Files.isRegularFile(git, NOFOLLOW_LINKS)) return false
        val head = try { Files.newInputStream(git).use { String(it.readNBytes(4096)) } } catch (_: IOException) { return false }
        return head.startsWith("gitdir:") && "/worktrees/" in head.lineSequence().first().replace('\\', '/')
    }

    /** The directories in [dir] (no links), sorted by name, and the number of entries read: at most [limit]. Empty when it cannot be read. */
    private fun subdirectories(dir: Path, limit: Int): Pair<List<Path>, Int> {
        val out = ArrayList<Path>()
        var read = 0
        try {
            // the attributes come with the listing (no system call per entry on Windows), depth 1: the directories arrive as files
            Files.walkFileTree(dir, emptySet(), 1, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isDirectory) out.add(file)
                    return if (++read >= limit) FileVisitResult.TERMINATE else FileVisitResult.CONTINUE
                }
                override fun visitFileFailed(file: Path, e: IOException) = FileVisitResult.CONTINUE
            })
        } catch (_: IOException) {
        }
        out.sortBy { it.fileName.toString() }
        return out to read
    }
}
