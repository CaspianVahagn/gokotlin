// P-473: a compiler temporary that is read once, with nothing between that could change its value, is not written: the arguments of an inlined function stay where the body reads them
class Tx(val name: String) {
    fun query(ctx: String, sql: String, arg: Int): Int? = if (arg > 0) "$name/$ctx/$sql/$arg".length else null
}

const val COLUMNS = "id, name"

inline fun <T> Tx.first(ctx: String, sql: String, arg: Int, row: (Int) -> T): T? {
    val r = query(ctx, sql, arg) ?: return null
    return row(r)
}

inline fun <T> Tx.with(ctx: String, block: (String) -> T): T {
    println("begin $name $ctx")
    return block(ctx)
}

class Queries(private val tx: Tx, val ctx: String, val table: Table) {
    // `val` paths and a constant text, each read once
    fun name(id: Int): String? = tx.first(ctx, "SELECT $COLUMNS FROM users", id) { "row $it" }

    // a path of two `val`s
    fun rows(): Boolean = table.rows.isNotEmpty() && table.head.rows.isEmpty()

    // a `val` list that the template of `add` writes twice, and the value that `add` returns
    fun add(id: Int): Boolean = table.items.add(id)

    fun take(): Int = table.items.removeAt(table.items.size - 1)
}

class Table(val rows: List<String>, val items: MutableList<Int>, val next: Table?) {
    val head: Table get() = next ?: this
}

fun context(n: Int): String = "ctx$n"

// a call that is the first thing the body evaluates
inline fun begin(ctx: String): Int {
    val n = ctx.length
    return n + 1
}

inline fun readWhile(b: ByteArray, start: Int, pred: (Byte) -> Boolean): Int {
    var j = start
    while (j < b.size && pred(b[j])) j++
    return j
}

fun isDigit(b: Byte): Boolean = b >= 48 && b <= 57

inline val Byte.u: Int get() = toInt() and 0xff

fun digits(b: ByteArray): Int = readWhile(b, 0) { isDigit(it) }

// C6: the operands of `&&` and `||` stay one condition
fun mark(b: ByteArray, i: Int): Boolean = i + 2 < b.size && b[i].u == 0xef && b[i + 1].u == 0xbf && b[i + 2].u == 0xbd

fun edge(b: ByteArray, i: Int): Boolean = i >= b.size || b[i].u == 10

// temporaries of arguments that are read in the order they were given
inline fun join(a: String, b: String): String = a + "-" + b

fun joined(): String = join(context(1), context(2))

fun main() {
    val q = Queries(Tx("tx"), "bg", Table(listOf("a"), mutableListOf(1), Table(listOf(), mutableListOf(), null)))
    println(q.name(1))
    println(q.name(0))
    println(q.rows())
    println(q.add(5))
    println(q.take())
    println(begin(context(10)))
    println(q.table.next?.let { it.rows.size })
    println(digits("123ab".encodeToByteArray()))
    println(digits("12".encodeToByteArray()))
    println(mark(byteArrayOf(-17, -65, -67), 0))
    println(mark(byteArrayOf(-17, -65), 0))
    println(edge(byteArrayOf(10), 0))
    println(edge(byteArrayOf(10), 3))
    println(joined())
    println(Tx("t").with(context(3)) { it.length })
}
