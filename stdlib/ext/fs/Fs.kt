// gokt-ext-go: os io io/fs path/filepath bufio errors
//
// P-281 (ADR-0038, spec 08 section 3): files and lifetimes over `os` / `io/fs`. A compiler-shipped extension source: every declaration is `inline`, so it emits no Go
// of its own. Modes are Go's defaults, `0o644` for files and `0o755` for directories, written `FileMode("644".toInt(8))` (ADR-0049 folds it to `fs.FileMode(0o644)`).
// Cleanup errors follow spec 08 0.2: a release (a file opened for reading, a temporary file or directory) drops its error through `closeResult()` / `removeAllResult()`;
// a close that completes a write is checked and thrown. Every body that owns a resource is a `try { .. } finally { .. }` that ends it (`return try` where the body has a value), the form that gives
// the `defer` of P-248 when the call ends a function (a block body, or since P-294 the expression body `fun f() = forEachLine(..)` of a Unit call). Walking a tree is P-288 (`walk`, `walkFiles`); moving and deleting are not offered (`rename`, `remove`, `removeAll` are the stubs).
@file:Suppress("NOTHING_TO_INLINE")

package gokotlin.fs

import go.bufio.newScanner
import go.io.copy
import go.io.fs.FS
import go.io.fs.FileMode
import go.io.fs.DirEntry
import go.io.fs.errNotExist
import go.io.fs.walkDir as fsWalkDir
import go.io.fs.readFile as fsReadFile
import go.errors.`is`
import go.os.*
import go.path.filepath.base
import go.path.filepath.dir as parentDir
import go.path.filepath.walkDir as pathWalkDir

// ---- read

/** `string(os.ReadFile(path))`. Throws the `GoError` of `os.ReadFile` (also for a missing file: [readTextOrNull] returns null instead). */
inline fun readText(path: String): String = readFile(path).decodeToString()

/** Like [readText], but null when the file does not exist (`fs.ErrNotExist`); every other error is thrown. */
inline fun readTextOrNull(path: String): String? =
    try {
        readFile(path).decodeToString()
    } catch (e: GoError) {
        if (`is`(e, errNotExist)) null else throw e
    }

/** `string(fs.ReadFile(fsys, name))` over any `fs.FS` (`dirFS`, an embedded `FS`, `os.Root.FS()`). */
inline fun FS.readText(name: String): String = fsReadFile(this, name).decodeToString()

/** Calls [onLine] for every line of the file (`bufio.Scanner`, the line break is not part of the line); the file is closed afterwards and `scanner.Err()` is thrown. A line over 64 KiB throws `bufio.ErrTooLong`. */
inline fun forEachLine(path: String, onLine: (String) -> Unit) {
    val f = open(path)
    try {
        val scanner = newScanner(f)
        while (scanner.scan()) onLine(scanner.text())
        val err = scanner.err()
        if (err != null) throw err
    } finally {
        f.closeResult()
    }
}

/** `os.Stat`: true for a file or a directory, false for `fs.ErrNotExist`; every other error is thrown. */
inline fun exists(path: String): Boolean =
    try {
        stat(path)
        true
    } catch (e: GoError) {
        if (`is`(e, errNotExist)) false else throw e
    }

// ---- write

/** `os.WriteFile(path, []byte(text), perm)`: creates or truncates the file (mode [perm] only when it is created); the close is part of `WriteFile` and its error is thrown. */
inline fun writeText(path: String, text: String, perm: FileMode = FileMode("644".toInt(8))) {
    writeFile(path, text.toByteArray(), perm)
}

/** Appends [text] (`O_WRONLY|O_CREATE|O_APPEND`, mode [perm] when created); the close completes a write and is checked, its error is thrown. */
inline fun appendText(path: String, text: String, perm: FileMode = FileMode("644".toInt(8))) {
    val f = openFile(path, O_WRONLY or O_CREATE or O_APPEND, perm)
    try {
        f.writeString(text)
    } catch (e: Throwable) {
        f.closeResult()
        throw e
    }
    f.close()
}

/** `os.MkdirAll(path, 0o755)`. */
inline fun mkdirAll(path: String) {
    mkdirAll(path, FileMode("755".toInt(8)))
}

/** Copies one file: [dst] is created or truncated with mode [perm]; the close of [dst] is checked, the close of [src] is a release. */
inline fun copyFile(src: String, dst: String, perm: FileMode = FileMode("644".toInt(8))) {
    val input = open(src)
    try {
        val output = openFile(dst, O_WRONLY or O_CREATE or O_TRUNC, perm)
        try {
            copy(output, input)
        } catch (e: Throwable) {
            output.closeResult()
            throw e
        }
        output.close()
    } finally {
        input.closeResult()
    }
}

/** `os.CopyFS(dst, os.DirFS(src))`: copies a directory tree, never overwrites (`fs.ErrExist`); files get `0o666` plus the execute bits, directories `0o777`, before the umask. */
inline fun copyTree(src: String, dst: String) {
    copyFS(dst, dirFS(src))
}

// ---- lifetimes

/**
 * Writes [path] atomically: [content] writes a temporary file in the same directory, which is then `Chmod`ed to [perm], synced, closed (the close is checked) and renamed over [path].
 * When the block or any step throws, the temporary file is closed and removed (errors of that cleanup are dropped) and [path] is untouched.
 */
inline fun writeAtomic(path: String, perm: FileMode = FileMode("644".toInt(8)), content: File.() -> Unit) {
    val tmp = createTemp(parentDir(path), base(path) + ".*.tmp")
    var done = false
    try {
        tmp.content()
        tmp.chmod(perm)
        tmp.sync()
        tmp.close()
        rename(tmp.name(), path)
        done = true
    } finally {
        if (!done) {
            tmp.closeResult()
            removeResult(tmp.name())
        }
    }
}

/** `os.MkdirTemp("", pattern)`, runs [block] with the directory and removes it with everything in it on every way out (`os.RemoveAll`, its error dropped). */
inline fun <T> withTempDir(pattern: String = "gokt-*", block: (dir: String) -> T): T {
    val dir = mkdirTemp("", pattern)
    return try {
        block(dir)
    } finally {
        removeAllResult(dir)
    }
}

// ---- walk (P-288)

/**
 * `filepath.WalkDir(root, ..)`: [visit] gets the path (root joined with the relative path) and the entry of every file and directory, in lexical order per directory. It returns `null` to go on,
 * `skipDir` (a directory: skip it; a file: skip the rest of its directory) or `skipAll` (end the walk), or another error, which ends the walk and is thrown. An error of Go's walk (the root or a directory
 * that cannot be read) is thrown without calling [visit], so `entry` is never null. The block is one Go func literal: no non-local `return`, `return@walk` leaves it.
 */
inline fun walk(root: String, crossinline visit: (path: String, entry: DirEntry) -> GoError?) {
    pathWalkDir(root) { path, entry, err -> if (err != null) err else visit(path, entry) }
}

/** `fs.WalkDir(fsys, root, ..)` over any `fs.FS` (`dirFS`, an embedded `FS`, `os.Root.FS()`); paths are relative to the `FS` and use `/`. Same visitor rules as [walk]. */
inline fun FS.walk(root: String = ".", crossinline visit: (path: String, entry: DirEntry) -> GoError?) {
    fsWalkDir(this, root) { path, entry, err -> if (err != null) err else visit(path, entry) }
}

/** Every entry under [root] that is not a directory (a file, a symlink), as `filepath.WalkDir` gives the path, in walk order; any error is thrown. */
inline fun walkFiles(root: String): List<String> {
    val out = mutableListOf<String>()
    pathWalkDir(root) { path, entry, err ->
        if (err != null) err else {
            if (!entry.isDir()) out.add(path)
            null
        }
    }
    return out
}

/** Like [walkFiles] over an `fs.FS`; paths are relative to the `FS`. */
inline fun FS.walkFiles(root: String = "."): List<String> {
    val out = mutableListOf<String>()
    fsWalkDir(this, root) { path, entry, err ->
        if (err != null) err else {
            if (!entry.isDir()) out.add(path)
            null
        }
    }
    return out
}
