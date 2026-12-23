// P-448 (MQ-018): smart casts of a parameter of an inline function that is given a value of a subtype.
interface Store {
    fun name(): String
}

class Gated : Store {
    override fun name(): String = "gated"
}

class Plain(val tag: String) : Store {
    override fun name(): String = "plain"
}

open class Base {
    open fun id(): String = "base"
}

class Derived : Base() {
    override fun id(): String = "derived"
}

class Broker(val store: Store)

fun use(s: Store): String = s.name()

inline fun withStore(store: Store?, block: (Broker?) -> Unit) {
    block(if (store != null) Broker(store) else null)
}

inline fun withBase(b: Base?, block: (String) -> Unit) {
    if (b != null) block(b.id()) else block("no base")
}

inline fun storeList(x: Store?, block: (List<Store>) -> Unit) {
    if (x != null) block(listOf(x))
    println(use(x ?: Gated()))
}

// smart casts to classes the argument is not
inline fun either(x: Store, block: () -> Unit) {
    if (x is Plain) println(x.tag) else if (x is Gated) println("is " + x.name())
    block()
}

inline fun describe(x: Any?, block: () -> Unit) {
    println(when (x) {
        is String -> x + "!"
        is Int -> "int ${x + 1}"
        is Plain -> "plain ${x.tag}"
        null -> "null"
        else -> "else"
    })
    block()
}

inline fun kind(x: Store?): String = when (x) {
    is Plain -> "p"
    is Gated -> "g"
    null -> "null"
    else -> "?"
}

fun main() {
    val g = Gated()
    withStore(g) { println(it?.store?.name()) }
    withStore(Gated()) { println(it?.store?.name()) }
    withStore(null) { println(it?.store?.name()) }
    val none: Gated? = null
    withStore(none) { println(it?.store?.name()) }
    val some: Gated? = g
    withStore(some) { println(it?.store?.name()) }
    val st: Store = g
    withStore(st) { println(it?.store?.name()) }
    val d = Derived()
    withBase(d) { println(it) }
    withBase(null) { println(it) }
    storeList(g) { println(it.size) }
    val p = Plain("t")
    either(g) { println("1") }
    either(p) { println("2") }
    either(Plain("u")) { println("3") }
    val s = "text"
    val i = 4
    describe(s) { println("4") }
    describe(i) { println("5") }
    describe(p) { println("6") }
    describe(g) { println("7") }
    describe(null) { println("8") }
    describe(Plain("v")) { println("9") }
    describe(listOf(1)) { println("10") }
    val xs = listOf(1)
    describe(xs) { println("11") }
    println(kind(g))
    println(kind(p))
    println(kind(none))
}
