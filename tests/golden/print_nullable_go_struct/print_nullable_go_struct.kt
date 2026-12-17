import go.io.Reader
import go.io.fs.FS
import go.io.fs.PathError
import go.os.open
import go.strings.newReader
import go.testing.fstest.MapFS

// P-360 (Q840): a nullable Go struct pointer (`*fs.PathError`) prints `null` when it is null (Go's fmt prints `<nil>`);
// a non-null value prints what the non-null static type prints. (A string template of a Go struct has no toString: a diagnostic.)
fun errOf(path: String): Any? = try {
    open(path)
    null
} catch (e: GoError) {
    e.err
}

fun main() {
    // a nullable static type: null, then the value
    val p: PathError? = null
    println(p)
    val missing = errOf("/nonexistent/x.txt") as PathError
    val q: PathError? = missing
    println(q)
    println(q?.op)

    // the non-null static type of the same value
    val r: PathError = missing
    println(r)
    println(r.op)

    // a nullable Go interface (`fs.FS`, `io.Reader`): nil prints `null`; a non-null one prints what fmt prints for it (P-360, Q-P360-1)
    val f: FS? = null
    println(f)
    val dir: FS? = MapFS()
    println(dir)
    val d: FS = MapFS()
    println(d)
    val rd: Reader? = null
    println(rd)
    val rd2: Reader? = newReader("abc")
    println(rd2)
    println(newReader("abc"))
}
