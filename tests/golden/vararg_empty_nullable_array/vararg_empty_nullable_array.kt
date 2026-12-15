// P-325 (MK-17): a `vararg` call without arguments gives Go's nil slice, and a nullable array is the slice with nil as null (ADR-0019, P-166). The function
// makes its vararg non-nil on entry (`if opts == nil { opts = []int{} }`) where the body may let it reach a nullable place: an empty vararg is an empty array, not null.

// the goktmark shape: an option stores the vararg in a nullable property, read later with `!!`
class Config {
    var ints: IntArray? = null
    var names: Array<out String>? = null
    var bytes: ByteArray? = null
}

fun ints(vararg opts: Int): (Config) -> Unit = { c -> c.ints = opts }

fun names(vararg opts: String): (Config) -> Unit = { c -> c.names = opts }

fun bytes(vararg opts: Byte): (Config) -> Unit = { c -> c.bytes = opts }

fun report(label: String, c: Config) {
    println("$label: ints ${c.ints!!.size} ${c.ints?.size} ${c.ints?.size ?: -1} ${c.ints == null}")
    println("$label: names ${c.names!!.size} ${c.names?.size} ${(c.names ?: arrayOf("x")).size} ${c.names == null}")
    println("$label: bytes ${c.bytes!!.size} ${c.bytes?.size} ${c.bytes?.size ?: -1} ${c.bytes != null}")
}

// the ticket's repro: a local that Kotlin does not smart-cast after the assignment (a lambda writes it)
fun f(vararg opts: Int): Int {
    var a: IntArray? = null
    val set = { a = opts }
    set()
    return a!!.size
}

// a vararg returned, passed on to a non-null parameter, captured, stored by a constructor and through an interface
fun same(vararg xs: String): Array<out String> = xs

fun widen(p: IntArray): IntArray? = p

fun passOn(vararg xs: Int): Boolean = widen(xs) == null

fun later(vararg xs: Int): () -> IntArray? = { xs }

class Holder(vararg val held: Int) {
    val view: IntArray? = held
}

interface Source {
    fun take(vararg xs: Long): LongArray?
}

class Plain : Source {
    override fun take(vararg xs: Long): LongArray? = xs
}

// a spread of a vararg into another vararg function: the callee makes its own parameter non-nil
fun forward(vararg xs: Int): Int = f(*xs)

// only read: no check on entry (size, index, a loop, joinToString, a copy)
fun readOnly(vararg xs: Int): String {
    var sum = 0
    for (x in xs) sum += x
    val first = if (xs.size > 0) xs[0] else -1
    return "${xs.size} $first $sum [${xs.joinToString()}] ${xs.toList()}"
}

fun main() {
    val empty = Config()
    ints()(empty)
    names()(empty)
    bytes()(empty)
    report("empty", empty)
    val full = Config()
    ints(1, 2)(full)
    names("a")(full)
    bytes(7)(full)
    report("full", full)

    println(f())
    println(f(1, 2, 3))
    val s: Array<out String>? = same()
    println(s == null)
    println(s?.size ?: -1)
    println(passOn())
    println(later()() == null)
    println(Holder().view == null)
    println(Holder().view?.size)
    val src: Source = Plain()
    println(src.take() == null)
    println(forward())
    println(readOnly())
    println(readOnly(4, 5))

    // arrays the program makes are never null, also a spread copy of an empty one
    val none = intArrayOf()
    val a1: IntArray? = intArrayOf(*none)
    val a2: Array<String>? = arrayOf(*arrayOf<String>())
    val a3: IntArray? = intArrayOf()
    val a4: Array<String>? = arrayOf()
    val a5: ByteArray? = ByteArray(0)
    val a6: IntArray? = none.copyOf()
    println("${a1 == null} ${a2 == null} ${a3 == null} ${a4 == null} ${a5 == null} ${a6 == null}")
}
