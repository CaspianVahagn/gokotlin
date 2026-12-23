// P-380 (ADR-0056): a private / internal `val` table of constant size is a Go array (`[256]bool`); every use other than `t[i]`, `t.size` and the
// initialiser is the slice over it (`t[:]`), so aliasing and mutation stay Kotlin's. The forms that do not qualify stay slices.

const val SIZE = 16

// qualifying: a top-level table filled by `.also`, read with a masked byte index (no bounds check in Go)
private val spaceTable = BooleanArray(256).also {
    for (c in " \t\n\r") it[c.code] = true
}

fun isSpace(b: Byte): Boolean = spaceTable[b.toInt() and 0xff]

// qualifying: internal, a `const val` size, the zero value
internal val flags = IntArray(SIZE)

// qualifying: `Array(N) { }`, `IntArray(N) { }`, `.apply { }`, `arrayOfNulls` of a reference element
private val names = Array(4) { "n$it" }
private val squares = IntArray(8) { it * it }
private val weights = LongArray(4).apply { this[0] = 10L; this[3] = this[0] * 2 }
private val escapes = arrayOfNulls<ByteArray>(256).also {
    it['<'.code] = "&lt;".encodeToByteArray()
    it['>'.code] = "&gt;".encodeToByteArray()
}

// the limit: 4096 elements qualify, 4097 do not
private val atLimit = ByteArray(4096)
private val overLimit = ByteArray(4097)

// not qualifying: public, var, a size that is no constant, nullable, a temporary that escapes its initialiser
val publicTable = IntArray(4)
private var varTable = IntArray(4)
private val sized = IntArray(SIZE * 2 - flags.size)
private val nullable: IntArray? = IntArray(4)
private var saved = IntArray(0)
private val escaping = IntArray(4).also { saved = it }

fun mark(t: BooleanArray, i: Int) { t[i] = true }
fun total(xs: IntArray): Int = xs.sum()

class Parser {
    // qualifying members: the zero value, a reference element, a temporary filled by `.also`
    private val triggerable = BooleanArray(256)
    private val parsers = arrayOfNulls<MutableList<String>>(256)
    private val counts = IntArray(SIZE).also { it[0] = 1 }
    private val rejectable = BooleanArray(256)

    // not qualifying: public
    val visible = IntArray(2)

    fun add(c: Char, name: String) {
        triggerable[c.code] = true
        val list = parsers[c.code] ?: mutableListOf<String>().also { parsers[c.code] = it }
        list += name
        counts[c.code and 15] += 1
        // the receiver is read before the value (a loop), a `val` field of `this` in place (P-450)
        rejectable[c.code] = parsers[c.code]!!.all { it.length > 4 }
    }

    fun addTo(first: Parser, c: Char) {
        var p = first
        // the field of a `var` receiver that the value changes: a temporary that points to the array, `_t1 := &p.rejectable`
        p.rejectable[c.code] = parsers[c.code]!!.all { p = this; it.length > 4 }
        println(p === this)
    }

    fun rejects(c: Char): Boolean = rejectable[c.code and 0xff]

    fun parse(s: String): List<String> {
        val out = ArrayList<String>()
        for (c in s) {
            if (!triggerable[c.code and 0xff]) continue
            parsers[c.code and 0xff]?.let { out.addAll(it) }
        }
        return out
    }

    fun countsText(): String = counts.contentToString()
}

class Box<T> {
    // not qualifying: the element type is a type parameter; qualifying: a concrete element type in a generic class
    private val slots = arrayOfNulls<T>(2)
    private val typed = arrayOfNulls<String>(2)
    fun put(i: Int, v: T, s: String) { slots[i] = v; typed[i] = s }
    fun get(i: Int): T? = slots[i]
    fun text(i: Int): String? = typed[i]
}

open class Base {
    // qualifying: private in an open class (a field of the Base struct, filled in its init function)
    private val table = IntArray(4).also { it[2] = 2 }
    // not qualifying: an internal property of an open class has accessor methods
    internal val shared = IntArray(2)
    fun at(i: Int): Int = table[i] + shared.size
}

class Derived : Base()

object Tables {
    private val digits = IntArray(10) { it * 10 }
    fun digit(i: Int): Int = digits[i]
}

class Holder {
    companion object {
        private val table = IntArray(4).also { it[1] = 7 }
        fun at(i: Int): Int = table[i]
    }
}

fun main() {
    println(isSpace(' '.code.toByte()))
    println(isSpace('x'.code.toByte()))
    println(isSpace((-1).toByte()))

    // size, indices, lastIndex: Go constants
    println(flags.size)
    println(squares.lastIndex)
    var sum = 0
    for (i in squares.indices) sum += squares[i]
    println(sum)
    // iteration: a range over the slice of the array (no copy)
    for (s in names) print("$s ")
    println()
    for ((i, w) in weights.withIndex()) print("$i=$w ")
    println()

    // a write through a function that takes the array: the same memory
    val trig = BooleanArray(4)
    mark(trig, 1)
    println(trig[1])
    // aliasing: `val a = t` is the slice over the table, a write through it is seen in the table
    val alias = squares
    alias[1] = 100
    println(squares[1])
    // copies stay copies
    val copy = squares.copyOf()
    copy[2] = -1
    println(squares[2])
    println(copy.contentEquals(squares))
    flags.fill(3)
    flags[0] += 2
    println(flags.contentToString())
    println(total(flags))
    println(escapes['<'.code]?.decodeToString())
    println(escapes['a'.code] == null)
    println(atLimit.size)
    println(overLimit.size)
    println("${names.contentToString()} ${weights.contentToString()}")

    publicTable[0] = 1
    varTable = IntArray(2)
    println(publicTable[0] + varTable.size + sized.size + (nullable?.size ?: 0))
    saved[0] = 9
    println(escaping[0])

    val p = Parser()
    p.add('*', "emphasis")
    p.add('*', "strong")
    p.add('`', "code")
    println(p.parse("a*b`c"))
    println(p.countsText())
    println("${p.rejects('*')} ${p.rejects('`')} ${p.rejects('x')}")
    val other = Parser()
    other.add('x', "longer")
    other.addTo(p, 'x')
    println("${p.rejects('x')} ${other.rejects('x')}")
    println(p.visible.size)

    val box = Box<Int?>()
    box.put(1, 1, "one")
    println("${box.get(1)} ${box.text(1)}")
    println(Derived().at(2))
    println(Tables.digit(3))
    println(Holder.at(1))
}
