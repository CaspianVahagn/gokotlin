import go.go.scanner.ErrorList
import go.go.token.Position
import go.io.Reader
import go.io.WriterTo
import go.io.fs.FS
import go.io.fs.PathError
import go.io.fs.ReadFileFS
import go.io.fs.StatFS
import go.os.open
import go.strings.newReader
import go.testing.fstest.MapFS
import go.testing.fstest.MapFile
import go.time.Duration
import go.time.Second

// P-322 (Q787): a value that Go hands out as an interface (`error`, `fs.FS`, `io.Reader`, `any`) is tested for and cast to a Go class with Go's type assertion:
// a struct pointer (`*fs.PathError`), a defined map / slice / basic type (`fstest.MapFS`, `scanner.ErrorList`, `time.Duration`) and another Go interface.

// the Go error of a failed call is the `err` of the GoError that Kotlin catches: `*fs.PathError` for os.Open
fun errOf(path: String): Any? = try {
    open(path)
    null
} catch (e: GoError) {
    e.err
}

fun files(): FS {
    val m = MapFS()
    val f = MapFile()
    f.data = "hi".encodeToByteArray()
    m["a.txt"] = f
    return m
}

// error -> *fs.PathError: `is` narrows, so the fields of the struct are read
fun describeErr(err: Any?): String {
    if (err is PathError) return err.op + " " + err.path
    return "not a PathError"
}

fun opOf(err: Any?): String = (err as PathError).op

fun pathOrNull(err: Any?): String? = (err as? PathError)?.path

// fs.FS -> fstest.MapFS (a defined map type): `as`, `as?` (the box `*fstest.MapFS`), `is`, `!is`, and the map read after the smart cast
fun mapSize(fsys: FS): Int = (fsys as MapFS).size

fun mapSizeOrNull(fsys: FS): Int? = (fsys as? MapFS)?.size

fun isMap(fsys: FS): Boolean = fsys is MapFS

fun notMap(fsys: FS): Boolean = fsys !is MapFS

fun firstFile(fsys: FS): String {
    if (fsys is MapFS) return fsys["a.txt"]!!.data.decodeToString()
    return "-"
}

// a Go interface -> another Go interface
fun readVia(fsys: FS): String = (fsys as ReadFileFS).readFile("a.txt").decodeToString()

fun canStat(fsys: FS): Boolean = fsys is StatFS

fun writerTo(r: Reader): Boolean = (r as? WriterTo) != null

// `!is` and return: the rest of the function reads the MapFS (its Go method too); a `when` on the interface value; a nullable operand; a type parameter
fun readOrDash(fsys: FS?): String {
    if (fsys !is MapFS) return "-"
    return fsys.readFile("a.txt").decodeToString() + " of " + fsys.size
}

fun fsKind(fsys: FS): String = when (fsys) {
    is MapFS -> "map of " + fsys.size
    is StatFS -> "stat fs"
    else -> "fs"
}

fun <T> isMapT(x: T): Boolean = x is MapFS

// `as T?`: null passes, another type is the ClassCastException
fun mapOrNull(x: Any?): MapFS? = x as MapFS?

fun isMapOrNull(x: Any?): Boolean = x is MapFS?

fun pathErrorOrNull(x: Any?): PathError? = x as PathError?

// the result of `as? MapFS` is a `MapFS?`, the box `*fstest.MapFS`: as a parameter, with `?.` and `?:`, `== null`, into an `Any?` and an `FS?`, `!!`
fun boxed(m: MapFS?): String {
    val n = m?.size ?: -1
    val any: Any? = m
    val f: FS? = m
    return "" + n + " " + (m == null) + " " + (any is MapFS) + " " + (f is MapFS) + " " + (f == null)
}

fun forced(m: MapFS?): Int = m!!.size

// a `when` with several Go classes: Go's type switch, the first branch that matches wins (a MapFS is also a ReadFileFS)
fun kind(x: Any?): String = when (x) {
    is PathError -> "path error " + x.op
    is MapFS -> "map fs of " + x.size
    is ErrorList -> "error list of " + x.size
    is Duration -> "duration " + x.seconds()
    is ReadFileFS -> "read-file fs"
    is Reader -> "reader"
    null -> "null"
    else -> "other"
}

fun main() {
    val missing = errOf("/nonexistent/x.txt")
    println(describeErr(missing))
    println(describeErr("text"))
    println(opOf(missing))
    println(pathOrNull(missing))
    println(pathOrNull(42))

    val fsys = files()
    println(mapSize(fsys))
    println(mapSizeOrNull(fsys))
    println(isMap(fsys))
    println(notMap(fsys))
    println(firstFile(fsys))
    println(readVia(fsys))
    println(canStat(fsys))
    println(writerTo(newReader("abc")))
    println(readOrDash(fsys))
    println(readOrDash(null))
    println(fsKind(fsys))
    println(isMapT(fsys))
    println(isMapT("x"))
    println(boxed(fsys as? MapFS))
    println(boxed(null))
    println(forced(mapOrNull(fsys)))

    println(mapOrNull(null))
    println(mapOrNull(fsys)?.size)
    println(isMapOrNull(null))
    println(isMapOrNull("x"))
    println(pathErrorOrNull(missing)?.op)
    println(pathErrorOrNull(null) == null)

    // a defined slice type that Go returns as an `error`
    val errs = ErrorList()
    errs.add(Position(), "bad")
    val listErr = errs.err()?.err
    println(listErr is ErrorList)
    println((listErr as ErrorList)[0].msg)

    println(kind(missing))
    println(kind(fsys))
    println(kind(listErr))
    println(kind(Second))
    println(kind(newReader("r")))
    println(kind(null))
    println(kind(3))
    val d: Any = Second
    println((d as? Duration)?.milliseconds())

    // a failed `as` is Kotlin's ClassCastException, `as` of null its NullPointerException
    try {
        println(mapOrNull(missing))
    } catch (e: ClassCastException) {
        println("caught: " + e.message)
    }
    try {
        println(opOf(null))
    } catch (e: NullPointerException) {
        println("caught: " + e.message)
    }
    println(opOf("not an error"))
}
