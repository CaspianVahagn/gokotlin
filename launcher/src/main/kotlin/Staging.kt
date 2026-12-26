import go.os.mkdirTemp
import go.os.removeAll
import go.os.rename
import go.path.filepath.join
import go.time.Hour
import go.time.Millisecond
import go.time.since
import go.time.sleep

// P-646: several `gokt` processes may fill `~/.gokt` at the same time (an IDE sync beside a build in the shell, a parallel CI). None of them takes a lock: each puts its
// installation together in a directory of its own and renames the finished one into place, and the first one there wins. A killed process leaves only its own directory.

/**
 * A new directory below [root] that no other process uses, `<prefix>.part-<number>`; the caller removes it when it is done. What processes that were killed left behind
 * is removed here once it is a day old (a younger one may belong to a process that is still downloading).
 */
fun stagingDir(root: String, prefix: String): String {
    ensureDir(root)
    for (name in listNames(root)) {
        // `.part` / `download-`: the shared and the private names of earlier versions of gokt
        if (!name.contains(".part") && !name.startsWith("download-")) continue
        val path = join(root, name)
        val info = go.os.statResult(path).getOrNull() ?: continue
        if (!info.isDir() || since(info.modTime()) < Hour * 24) continue
        try {
            removeAll(path)
        } catch (e: GoError) {
            // somebody else's file or another process removing it: it does not matter for this installation
        }
    }
    return mkdirTemp(root, "$prefix.part-")
}

/**
 * Renames the finished directory [built] (in a [stagingDir]) to [target] in one step. When another process was first and its [target] is [complete], that one stays and
 * [built] is left to be removed with its staging directory. A [target] that is not complete (damaged, or an installation that is to be replaced) is moved next to [built]
 * first. Tried for two seconds: on Windows a virus scanner may hold a new file for a moment, and a directory with a running program cannot be moved.
 */
fun installDir(built: String, target: String, complete: () -> Boolean) {
    var attempt = 1
    while (true) {
        try {
            rename(built, target)
            return
        } catch (e: GoError) {
            if (complete()) return
            if (attempt == 20) throw e
        }
        if (exists(target)) {
            try {
                rename(target, "$built.old-$attempt")
            } catch (e: GoError) {
                // moved by another process, or in use: the next attempt sees which
            }
        }
        sleep(Millisecond * 100)
        attempt++
    }
}

/** Renames the finished file [built] to [target] in one step; a [target] that cannot be replaced (on Windows: a program that is running) stays. */
fun installFile(built: String, target: String) {
    try {
        rename(built, target)
    } catch (e: GoError) {
        if (!isFile(target)) throw e
    }
}
