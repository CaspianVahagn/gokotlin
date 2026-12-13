import go.fmt.sprint
import go.io.Closer
import go.io.ReadCloser
import go.io.nopCloser
import go.io.readAll
import go.io.fs.FileMode
import go.os.File
import go.os.mkdirTemp
import go.os.open
import go.os.readFile
import go.os.readFileResult
import go.os.removeAllResult
import go.os.stat
import go.os.writeFile
import go.strings.newReader
import gokotlin.fs.writeText

// P-291 (spec 08 X8): readable Go for a dropped error, a vararg forwarded to Go, `string(b)`, raw strings and Go constants as arguments.

// the fResult twin in a finally, on a val: `defer f.Close()`; the same call as a statement: `_ = f.Close()`
fun firstLine(path: String): String {
    val f = open(path)
    try {
        val text = readAll(f).decodeToString()
        return text.substringBefore("\n")
    } finally {
        f.closeResult()
    }
}

fun closeTwice(path: String): String {
    val f = open(path)
    f.closeResult()
    f.closeResult()
    return "closed"
}

// not deferred as it is (the func literal stays): a var that the try block changes
fun reopened(a: String, b: String): String {
    var f: File = open(a)
    try {
        f.closeResult()
        f = open(b)
        return readAll(f).decodeToString().length.toString()
    } finally {
        f.closeResult()
    }
}

// a Go package function whose arguments are a val: `defer os.RemoveAll(dir)`; one with a computed argument keeps the func literal
fun inTempDir(): Int {
    val dir = mkdirTemp("", "p291-*")
    try {
        writeFile(dir + "/a.txt", "one".encodeToByteArray(), FileMode("644".toInt(8)))
        return readFile(dir + "/a.txt").size
    } finally {
        removeAllResult(dir)
    }
}

fun inTempSub(): Int {
    val dir = mkdirTemp("", "p291-*")
    try {
        return dir.length - dir.length
    } finally {
        removeAllResult(dir + "/sub")
        removeAllResult(dir)
    }
}

// a Go error dropped by an empty `catch (_: Throwable)`: `_ = c.Close()`
fun quietClose(c: Closer) {
    try { c.close() } catch (_: Throwable) {}
}

// an interface checked by `!!` into a val: `defer body.Close()`; a parameter (Go may pass nil) keeps the func literal
fun bodyOf(r: ReadCloser?): String {
    val body = r!!
    try {
        return readAll(body).decodeToString()
    } finally {
        try { body.close() } catch (_: Throwable) {}
    }
}

fun bodyOfParam(body: ReadCloser): String {
    try {
        return readAll(body).decodeToString()
    } finally {
        try { body.close() } catch (_: Throwable) {}
    }
}

// a Go call whose value nobody reads is an error check even when Kotlin would check its result for nil
fun exists(path: String): Boolean =
    try {
        stat(path)
        true
    } catch (e: GoError) {
        false
    }

// a vararg forwarded to a Go variadic: the elements at the call (`fmt.Sprint("a", n)`), none for an empty call; an element that has an effect or a var keeps the slice
inline fun show(vararg xs: Any?): String = sprint(*xs)

var calls = 0
fun next(): Int = ++calls

inline fun showAfter(vararg xs: Any?, suffix: () -> String): String {
    val s = suffix()
    return sprint(*xs) + s
}

fun main() {
    val dir = mkdirTemp("", "p291-main-*")
    val path = dir + "/t.txt"
    writeText(path, "first\nsecond\n", FileMode("600".toInt(8)))
    println(firstLine(path))
    println(closeTwice(path))
    writeText(dir + "/u.txt", "four")
    println(reopened(path, dir + "/u.txt"))
    println(inTempDir())
    println(inTempSub())
    quietClose(nopCloser(newReader("x"))!!)
    println(bodyOf(nopCloser(newReader("body"))))
    println(bodyOfParam(nopCloser(newReader("param"))!!))
    try {
        bodyOf(null)
    } catch (e: NullPointerException) {
        println("null body")
    }
    println(exists(path))
    println(exists(dir + "/nope"))
    // string(b), also when the value is dropped
    println(readFile(path).decodeToString().length)
    readFile(path).decodeToString()
    readFileResult(path)
    removeAllResult(dir + "/none")

    val n = 7
    println(show("a", n, null))
    println(show())
    println(show(next(), next()))
    var v = 1
    println(show(v))
    v++
    println(showAfter(n, "b") { "/" + next() })

    // raw strings: a `"`, three lines of text; quoted: a backquote, one line break, a non-ASCII or a tab character
    println("{\"id\": 1}")
    println("{\"n\": " + n + ", \"s\": \"x\"}")
    println("line one\nline two\nline three")
    print("done\n")
    println("say \"hi\" to `x`")
    println("café \"q\"")
    println("tab\t\"x\"")
    println("back\\slash \"q\"")
    removeAllResult(dir)
}
