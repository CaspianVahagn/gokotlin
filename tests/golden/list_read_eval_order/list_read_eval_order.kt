// P-275 (Q674): the element of a `List` / `MutableList` (Go's slice index `ml[0]`) and the entry of a map that Go reads as the index `m[k]` are read before
// a later argument's call that changes them, as in Kotlin. Go leaves the order of an index and a call in one expression unspecified (gc reads after the
// call), so such a read is spilled to a temporary first: in plain call arguments, vararg elements, `a to b` entries and string templates.
// A read inside the arguments of a Go call that comes first needs no temporary: Go evaluates the arguments before that call, and the calls in order (Q675);
// so does an `Int` in a template, whose text is the call `strconv.Itoa(...)`. A call is anything that runs code of the program: also a constructor, the first
// use of an object or of a lazy companion, and `==` / a template of a class with its own `equals` / `toString`.

class Box(val v: Int)

class Counter(val xs: MutableList<Int>) {
    fun bump(): Int {
        xs[0] = xs[0] + 1
        return xs[0]
    }
}

fun pair(a: Int, b: Int) = "$a,$b"

fun show(b: Box?, x: Int) = "${b?.v},$x"

fun id(x: Int) = x

// a constructor and the first read of an object run code of their own (P-274 regression, fixed in P-275)
var counter = 0

class Bump(val n: Int) {
    init {
        counter += 10
    }
}

object Registry {
    val size: Int

    init {
        counter += 100
        size = 3
    }
}

class Holder {
    companion object {
        val size: Int

        init {
            counter += 1000
            size = 4
        }
    }
}

class Same(val k: Int) {
    override fun equals(other: Any?): Boolean {
        counter += 1
        return other is Same && other.k == k
    }

    override fun hashCode() = k
}

var label = "a"

class Labeller {
    override fun toString(): String {
        label = "z"
        return "t"
    }
}

fun use(a: Int, b: Bump) = "$a,${b.n}"

fun main() {
    // the repro
    val ml = mutableListOf(1)
    val setMl = { ml[0] = 9; 0 }
    println(listOf(ml[0], setMl()))
    ml[0] = 1
    println(pair(ml[0], setMl()))
    ml[0] = 1
    println(mapOf("a" to ml[0], "b" to setMl()))
    ml[0] = 1
    println("${ml[0]} ${setMl()}")
    // a `String` element is its own text in Go (no call reads it first), an `Int` is `strconv.Itoa(ml[0])`, a call that reads it before `setMl()`
    val sl = mutableListOf("x")
    val setSl = { sl[0] = sl[0] + "!"; "-" }
    println("${sl[0]} ${setSl()}")
    println(sl[0] + setSl())
    ml[0] = 1
    println(arrayOf(ml[0], setMl()).toList())
    // a read in an operand that is no Go call: the sum, a nested literal
    ml[0] = 1
    println(listOf(ml[0] + 1, setMl()))
    ml[0] = 1
    println(listOf(listOf(ml[0]), listOf(setMl())))
    // a read of a list that is a `val` field, before a method that changes it
    val c = Counter(mutableListOf(1))
    println(pair(c.xs[0], c.bump()))
    println("${c.xs[0]} ${c.bump()} ${c.xs[0]}")
    // a map entry Go reads as an index: a nullable class reference, a box the map holds itself
    val mb = mutableMapOf("k" to Box(1))
    val setMb = { mb["k"] = Box(9); 0 }
    println(show(mb["k"], setMb()))
    val mn = mutableMapOf<String, Int?>("k" to 1)
    val setMn = { mn["k"] = 9; 0 }
    println(listOf(mn["k"], setMn()))
    // `getOrPut` reads the entry as an index after its statements
    val mz = mutableMapOf("y" to 1)
    val setMz = { mz["z"] = 7; 0 }
    println(listOf(mz.getOrPut("z") { 5 }, setMz()))
    // a box the map does not hold is the call `rt.Lookup`, which Go orders: no temporary
    val mi = mutableMapOf("k" to 1)
    val setMi = { mi["k"] = 9; 0 }
    println(listOf(mi["k"], setMi()))
    // Q675: the read is an argument of a Go call that comes first (a function, a function value, a method): no temporary
    ml[0] = 1
    println(listOf(id(ml[0]), setMl()))
    ml[0] = 1
    val twice = { x: Int -> x * 2 }
    println(pair(twice(ml[0]), setMl()))
    val c2 = Counter(mutableListOf(1))
    println(listOf(id(c2.xs[0]), c2.bump()))
    // no temporary: no later call, or the read after the call
    ml[0] = 1
    println(listOf(ml[0], ml[0] + 1))
    println(listOf(setMl(), ml[0]))
    // a read before a constructor or an object's first use
    println(counter + Bump(2).n)
    println(listOf(counter, Bump(1).n))
    println(listOf(counter, Registry.size))
    println(counter)
    // a constructor as the later argument itself, a companion that initialises lazily, the program's `equals` and `toString` run code too
    counter = 0
    println(use(counter, Bump(2)))
    counter = 0
    println(listOf(counter, Holder.size))
    val s1 = Same(1)
    val s2 = Same(1)
    counter = 0
    println(listOf(counter, s1 == s2))
    val lab = Labeller()
    println("$label $lab")
    label = "a"
    println(label + lab)
    // no temporary: `ml.size` is Go's `len(ml)`, which runs no code
    ml[0] = 1
    println("${ml[0]} ${ml.size}")
}
