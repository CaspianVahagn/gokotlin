// P-473 (review): a variable that an elvis names (`val x = f() ?: <jump>`, `val x = f() ?: d`) narrows like any other `val`: one assertion per test, whose value the branch reads.
interface Op { fun name(): String }
interface Loud : Op { fun volume(): Int }
class Publish(val payload: List<Int>) : Op { override fun name() = "publish" }
class Shout(val level: Int) : Loud { override fun name() = "shout"; override fun volume() = level }
class Ping : Op { override fun name() = "ping" }
sealed class Shape
class Circle(val r: Int) : Shape()
class Square(val s: Int) : Shape()
open class Animal(val legs: Int)
class Dog(val tricks: List<String>) : Animal(4)
class Holder(val last: Any)

class Source(private val ops: List<Any>) {
    private var i = 0
    fun op(): Op? = if (i < ops.size) ops[i++] as Op else null
    fun shape(): Shape? = if (i < ops.size) ops[i++] as Shape else null
    fun any(): Any? = if (i < ops.size) ops[i++] else null
    fun animal(): Animal? = if (i < ops.size) ops[i++] as Animal else null
    fun holder(): Holder? = if (i < ops.size) ops[i++] as Holder else null
}

fun ops() = Source(listOf(Publish(listOf(1, 2)), Shout(7), Ping(), Publish(listOf(3))))

fun classTest(): Int {
    val src = ops()
    var bytes = 0
    while (true) {
        val op = src.op() ?: break
        if (op is Publish) {
            bytes += op.payload.size
        }
    }
    return bytes
}

fun interfaceTest(): Int {
    val src = ops()
    var n = 0
    while (true) {
        val op = src.op() ?: break
        if (op is Loud) n += op.volume() * op.volume() else n++
    }
    return n
}

fun chain(): Int {
    val src = ops()
    var n = 0
    while (true) {
        val op = src.op() ?: break
        if (n >= 0 && op is Publish && op.payload.size > 1) n += op.payload[1]
    }
    return n
}

fun notThenJump(): Int {
    val src = ops()
    var n = 0
    while (true) {
        val op = src.op() ?: return n
        if (op !is Publish) continue
        n += op.payload.size + op.payload[0]
    }
}

fun notChain(op0: Source): String {
    val op = op0.op() ?: return "none"
    if (op !is Loud || op.volume() < 5) return "quiet " + op.name()
    return "loud ${op.volume()}"
}

fun switched(): String {
    val src = ops()
    var s = ""
    while (true) {
        val op = src.op() ?: break
        when (op) {
            is Publish -> s += "p${op.payload.size}"
            is Loud -> s += "l${op.volume()}"
            else -> s += op.name()
        }
    }
    return s
}

fun sealedOf(src: Source): Int {
    val shape = src.shape() ?: throw IllegalStateException("no shape")
    return when (shape) {
        is Circle -> shape.r * 3
        is Square -> shape.s * shape.s
    }
}

fun opened(src: Source): Int {
    val a = src.animal() ?: return -1
    if (a is Dog) return a.tricks.size + a.legs
    return a.legs
}

fun ofAny(src: Source): Int {
    val v = src.any() ?: return -1
    if (v is String && v.length > 2) return v.length * 10
    if (v is Int) return v + 1
    return 0
}

// a class named like a Kotlin type, and the elements of a nullable list
class List2(val items: List<Op>, val tight: Boolean)

fun tight(src: Source): Boolean {
    val v = src.any() ?: return false
    if (v is List2) {
        return v.tight
    }
    return false
}

fun elements(l: List<Op>?): Int {
    val ops = l ?: return -1
    var n = 0
    for (op in ops) if (op is Publish) n += op.payload.size
    val first = ops.firstOrNull() ?: return n
    return if (first is Publish) n * first.payload[0] else n
}

fun afterAs(src: Source): Int {
    val op = src.op() ?: return -1
    op as Publish
    return op.payload.size + op.payload[0]
}

fun property(src: Source): Int {
    val h = src.holder() ?: return -1
    if (h.last is Publish) return h.last.payload.size
    return 0
}

fun inLambda(src: Source): Int {
    val op = src.op() ?: return -1
    if (op is Publish) {
        val f = { op.payload.size + 100 }
        return f()
    }
    return 0
}

// the right side has a value: the variable is assigned in the `if`
fun fallback(src: Source, d: Op): Int {
    val op = src.op() ?: d
    if (op is Publish) return op.payload.size
    if (op !is Loud) return -1
    return op.volume()
}

fun fallbackSwitch(src: Source, d: Op): String {
    val op = src.op() ?: d
    return when (op) {
        is Publish -> "p${op.payload.size}"
        is Loud -> "l${op.volume()}"
        else -> op.name()
    }
}

fun fallbackAs(src: Source, d: Op): Int {
    val op = src.op() ?: d
    op as Publish
    return op.payload.size
}

fun fallbackProperty(src: Source, d: Holder): Int {
    val h = src.holder() ?: d
    if (h.last is Publish) return h.last.payload.size
    return 0
}

fun fallbackAlias(a: Op?, d: Op): Int {
    val op = a ?: d
    if (a is Publish) return if (op is Publish) op.payload.size else -2
    if (op is Publish) return op.payload.size * 10
    return -1
}

fun direct(src: Source, d: Op): Int {
    if ((src.op() ?: d) is Publish) return 1
    return when (val op = src.op() ?: d) {
        is Loud -> op.volume()
        is Publish -> op.payload.size
        else -> 0
    }
}

fun main() {
    println("${classTest()} ${interfaceTest()} ${chain()} ${notThenJump()} ${switched()}")
    println("${notChain(ops())} ${notChain(Source(listOf()))} ${notChain(Source(listOf(Shout(9))))} ${notChain(Source(listOf(Shout(1))))}")
    println("${sealedOf(Source(listOf(Circle(2))))} ${sealedOf(Source(listOf(Square(3))))}")
    println("${opened(Source(listOf(Dog(listOf("sit")))))} ${opened(Source(listOf()))}")
    println("${ofAny(Source(listOf("abcd")))} ${ofAny(Source(listOf(4)))} ${ofAny(Source(listOf()))}")
    println("${afterAs(ops())} ${property(Source(listOf(Holder(Publish(listOf(1))))))} ${property(Source(listOf(Holder(3))))} ${inLambda(ops())}")
    println("${tight(Source(listOf(List2(listOf(), true))))} ${tight(Source(listOf(1)))} ${elements(null)} ${elements(listOf())} ${elements(listOf(Publish(listOf(4)), Ping()))}")
    try {
        println(afterAs(Source(listOf(Ping()))))
    } catch (e: ClassCastException) {
        println("cast failed")
    }
    val p = Publish(listOf(5, 6))
    println("${fallback(ops(), p)} ${fallback(Source(listOf()), p)} ${fallback(Source(listOf()), Ping())} ${fallback(Source(listOf()), Shout(8))}")
    println("${fallbackSwitch(Source(listOf()), p)} ${fallbackSwitch(Source(listOf(Shout(2))), p)} ${fallbackSwitch(Source(listOf()), Ping())} ${fallbackAs(Source(listOf()), p)}")
    println("${fallbackProperty(Source(listOf()), Holder(p))} ${fallbackAlias(null, p)} ${fallbackAlias(p, Ping())} ${fallbackAlias(null, Ping())} ${direct(ops(), p)} ${direct(Source(listOf()), p)}")
}
