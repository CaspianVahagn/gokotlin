import go.errors.*
import go.fmt.errorf
import go.io.fs.PathError
import go.os.errNotExist
import go.os.stat
import go.strconv.NumError
import go.strconv.errSyntax
import go.syscall.ECONNRESET
import go.syscall.ENOENT
import go.syscall.Errno

// P-868: a Go type with a method `Error() string` goes where Go takes an `error`
fun gone(e: GoError): Boolean = `is`(e, ECONNRESET)

fun caught(f: () -> Unit): GoError? = try { f(); null } catch (e: GoError) { e }

fun first(es: List<Errno>): Boolean = `is`(es[0], ENOENT)

fun code(e: GoErrorValue): String = "code ${e.asGoError().message}"

fun main() {
    val missing = caught { stat("/no/such/file") }!!
    println(gone(missing))
    println(`is`(missing, ENOENT))
    println(gone(caught { errorf("read: %w", ECONNRESET) }!!))
    println(gone(ECONNRESET.asGoError()))

    // a pointer type: *fs.PathError and *strconv.NumError
    val path = PathError().apply { op = "open"; path = "/x"; err = ENOENT.asGoError() }
    println(`is`(path, ENOENT))
    println(`is`(path, errNotExist))
    println(caught { unwrap(path) }?.message)
    val num = NumError().apply { func = "Atoi"; num = "x"; err = errSyntax }
    println(`is`(num, errSyntax))

    // a vararg, mixed with a GoError and null
    val joined = caught { join(ENOENT, missing, null, num) }
    println(joined?.message?.lines()?.size)
    println(`is`(joined, ENOENT))

    // null, a nullable value, a smart cast, an element
    val none: PathError? = null
    println(`is`(missing, null))
    println(caught { unwrap(none) }?.message)
    val some: PathError? = path
    if (some != null) println(`is`(some, ENOENT))
    println(first(listOf(ENOENT, ECONNRESET)))

    // as an exception: the text, equality, throw
    println(code(ENOENT))
    println(ENOENT.asGoError() == ENOENT.asGoError())
    println(ENOENT == ECONNRESET)
    path.err = ECONNRESET.asGoError()
    println(gone(path.asGoError()))
    println(caught { throw path.asGoError() }?.message)
}
