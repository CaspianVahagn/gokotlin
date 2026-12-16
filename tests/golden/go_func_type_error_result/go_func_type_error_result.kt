import go.context.background
import go.flag.FlagSet
import go.flag.ContinueOnError
import go.flag.newFlagSet
import go.io.discard
import go.io.fs.FS
import go.io.fs.FileMode
import go.io.fs.WalkDirFunc
import go.io.fs.errPermission
import go.io.fs.skipDir
import go.io.fs.walkDir
import go.io.fs.walkDirResult
import go.net.http.httptest.newRecorder
import go.net.http.httptest.newRequest
import go.net.http.httputil.ReverseProxy
import go.os.dirFS
import go.os.exec.commandContext
import go.os.mkdirAll
import go.os.mkdirTemp
import go.os.removeAll
import go.os.writeFile
import go.path.filepath.walk
import go.testing.fstest.MapFS
import go.testing.fstest.MapFile
import go.errors.`is`
import gokotlin.concurrent.withCancel

// P-287: a Kotlin lambda as a named Go func type whose result is an `error` (fs.WalkDirFunc, filepath.WalkFunc) and as a `func() error` field
// (exec.Cmd.Cancel). The lambda returns GoError? (null is a nil error); an exception it throws is the error that Go gets.
fun tree(): String {
    val root = mkdirTemp("", "walk-*")
    mkdirAll("$root/a/b", FileMode(493))
    mkdirAll("$root/c", FileMode(493))
    writeFile("$root/a/x.txt", "x".encodeToByteArray(), FileMode(420))
    writeFile("$root/a/b/y.txt", "yy".encodeToByteArray(), FileMode(420))
    writeFile("$root/c/z.txt", "zzz".encodeToByteArray(), FileMode(420))
    writeFile("$root/top.txt", "top!".encodeToByteArray(), FileMode(420))
    return root
}

// fs.WalkDir: lexical order; `skipDir` is fs.SkipDir itself, so WalkDir's `==` sees it; the `return@walkDir` from the inlined forEach returns it too
fun listed(fsys: FS, skipped: List<String>): List<String> {
    val out = mutableListOf<String>()
    walkDir(fsys, ".") { path, d, err ->
        if (err != null) return@walkDir err
        skipped.forEach { if (d.isDir() && path == it) return@walkDir skipDir }
        out.add(path)
        null
    }
    return out
}

// another error ends the walk, and the caller sees it as a GoError
fun stopsWith(fsys: FS): String {
    try {
        walkDir(fsys, ".") { path, _, _ -> if (path == "c") errPermission else null }
        return "walked"
    } catch (e: GoError) {
        return "GoError: " + e.message
    }
}

// P-342 (Q796): a thrown GoError is the Go error that it wraps, as for a Kotlin member of a Go method (P-329): `throw skipDir!!` skips the directory like
// `return skipDir`, and the walk ends without an error (fstest.MapFS: a Go map type written by index)
fun thrownSkip(): List<String> {
    val fsys = MapFS()
    fsys["a/x.txt"] = MapFile()
    fsys["a/b/y.txt"] = MapFile()
    fsys["c/z.txt"] = MapFile()
    fsys["top.txt"] = MapFile()
    val out = mutableListOf<String>()
    walkDir(fsys, ".") { path, d, _ ->
        if (d.isDir() && path == "a") throw skipDir!!
        out.add(path)
        null
    }
    out.add("walked")
    out.add("result=" + walkDirResult(fsys, ".") { path, _, _ -> if (path == "c") throw skipDir!! else null }.isSuccess)
    return out
}

// a thrown GoError of another Go error ends the walk with that error: the caller's GoError is equal to it (a new wrapper, not the thrown object)
fun thrownError(): String {
    val fsys = MapFS()
    fsys["a/x.txt"] = MapFile()
    val thrown = errPermission!!
    try {
        walkDir(fsys, ".") { path, _, _ -> if (path == "a") throw thrown else null }
        return "walked"
    } catch (e: GoError) {
        return "GoError: " + e.message + " equal=" + (e == thrown) + " is=" + `is`(e, errPermission)
    }
}

class Stop(val at: String) : Exception("stop at " + at)

// a thrown exception is the error: the walk ends and the caller catches the same exception
fun throwing(fsys: FS): String {
    val boom = Stop("a/x.txt")
    try {
        walkDir(fsys, ".") { path, _, _ ->
            if (path == boom.at) throw boom
            null
        }
        return "walked"
    } catch (e: Stop) {
        return "same=" + (e === boom) + " " + e.message
    }
}

fun failure(fsys: FS): String? = walkDirResult(fsys, ".") { _, _, _ -> throw IllegalArgumentException("bad") }.exceptionOrNull()?.message

// Go's error for a missing root is passed on as it is; the lambda cannot throw, so it needs no handler
fun missing(fsys: FS): Boolean {
    try {
        walkDir(fsys, "missing") { _, _, err -> err }
        return false
    } catch (e: GoError) {
        return e.message!!.contains("no such file")
    }
}

// the error parameter read as a GoError?, also in a closure; a local `result` and a captured `result` keep the name, the Go result is `result_1`
fun described(fsys: FS): List<String> {
    val result = mutableListOf<String>()
    try {
        walkDir(fsys, "missing") { path, _, err ->
            val text = { err?.message ?: "none" }
            result.add(path + ": " + text().contains("no such file") + " " + (err is GoError))
            val copy = err
            copy
        }
    } catch (e: GoError) {
        result.add("thrown")
    }
    return result
}

// a `try` in the lambda: the lambda keeps its Kotlin signature inside the wrapper of P-65
fun numbered(fsys: FS): List<Int> {
    val out = mutableListOf<Int>()
    walkDir(fsys, ".") { path, d, _ ->
        val n = try {
            path.length / (if (d.isDir()) 0 else 1)
        } catch (e: ArithmeticException) {
            -1
        }
        out.add(n)
        null
    }
    return out
}

// one parameter without a conversion (`flag.FlagSet.Func`, `func(string) error`); Go wraps the thrown exception into its own error
fun levels(args: List<String>): String {
    val flags: FlagSet = newFlagSet("levels", ContinueOnError)
    flags.setOutput(discard)
    var level = "info"
    flags.func("level", "the log level") { s ->
        if (s == "loud") throw IllegalArgumentException("no such level")
        level = s
        null
    }
    try {
        flags.parse(args)
        return level
    } catch (e: GoError) {
        return "GoError: " + e.message
    }
}

// a field of type func(http.ResponseWriter, *http.Request, error): no result, the error parameter is read as a GoError?
fun proxyErrors(): String {
    val proxy = ReverseProxy()
    var seen = "none"
    proxy.errorHandler = { w, _, err ->
        seen = err?.message ?: "nil"
        w.writeHeader(502)
    }
    val rec = newRecorder()
    proxy.errorHandler!!(rec, newRequest("GET", "/", null), errPermission)
    return seen + " " + rec.code
}

// filepath.Walk with filepath.WalkFunc; filepath.SkipDir is the same sentinel
fun sizes(root: String, skipped: String): List<String> {
    val out = mutableListOf<String>()
    walk(root) { path, info, err ->
        if (err != null) {
            err
        } else if (info.isDir() && path == root + "/" + skipped) {
            go.path.filepath.skipDir
        } else {
            if (!info.isDir()) out.add(path.removePrefix(root) + "=" + info.size())
            null
        }
    }
    return out
}

// a function value of the named type
fun counted(fsys: FS): Int {
    var n = 0
    val count: WalkDirFunc = { _, _, _ ->
        n++
        null
    }
    walkDir(fsys, ".", count)
    return n
}

// exec.Cmd.Cancel is a `func() error` field: Go calls it on a goroutine of its own when the context is done
fun cancelled(throwing: Boolean): String {
    val (ctx, cancel) = background().withCancel()
    val cmd = commandContext(ctx, "sleep", "5")
    var calls = 0
    cmd.cancel = {
        calls++
        cmd.process!!.kill()
        if (throwing) throw IllegalStateException("cancel failed")
        null
    }
    cmd.start()
    cancel()
    try {
        cmd.wait()
        return "exited"
    } catch (e: GoError) {
        return "${e.message} calls=$calls"
    }
}

fun main() {
    val root = tree()
    val fsys: FS = dirFS(root)!!
    println(listed(fsys, listOf("a/b")))
    println(listed(fsys, listOf("a", "c")))
    println(stopsWith(fsys))
    println(throwing(fsys))
    println(failure(fsys))
    println(missing(fsys))
    println(described(fsys))
    println(numbered(fsys))
    println(proxyErrors())
    println(levels(listOf("-level", "debug")))
    println(levels(listOf("-level", "loud")))
    println(sizes(root, ""))
    println(sizes(root, "a"))
    println(counted(fsys))
    println(cancelled(false))
    println(cancelled(true))
    println(thrownSkip())
    println(thrownError())
    removeAll(root)
}
