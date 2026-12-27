// P-703: a `val` that overrides a member in the body of an enum entry runs its initialiser once, also when a package variable reads it; `valueOf` names a nested enum in full
var evaluated = 0
fun next(s: String): String { evaluated++; return s + evaluated }

enum class Part(val m: Int) {
    ONCE(1) { override val t = next("once") },
    GETTER(2) { override val t: String get() = "getter" + ++reads },
    STATE(3) { val own = m * 10; override val t = "state$own"; override val n = own + 1 },
    CONSTANT(4) { override val t = "constant"; override val n = 5; override val empty: String? = null },
    LIST(5) { override val list = mutableListOf(1); init { list.add(2) } },
    NAMED(6) { override val t = "named " + name + ordinal; override fun show() = "$t $list" },
    BRANCH(7) { override val n = if (m > 5) { val q = listOf(m, 2).map { it * 2 }; q.sum() } else 0 },
    OTHER(8) { override val n = STATE.n + 1 },
    PLAIN(9);
    open val t: String = "plain"
    open val n: Int = 0
    open val empty: String? = "full"
    open val list: MutableList<Int> = mutableListOf()
    open fun show() = "$name $t $n $empty $list"
}
var reads = 0

interface HasId { val id: Int }
enum class Shop : HasId {
    X { override val id = square(3) }, Y { override val id = X.id + 1 }, Z { override val id = 9 }
}
fun square(k: Int): Int { evaluated += 100; return k * k }

class Box(val a: Int)
enum class Kept {
    ONLY { override val f = { x: Int -> x + ordinal + 1 }; override val box = Box(1) };
    abstract val f: (Int) -> Int
    abstract val box: Box
}

// the initialiser leads back to the property itself: it has the default value until it is set
enum class Self(val k: Int) {
    ONE(1) { override val v: Int = 5 + helper(this); override fun g(): Int = v };
    abstract val v: Int
    abstract fun g(): Int
}
fun helper(s: Self): Int = if (s.k > 5) s.g() else s.v + 2

// code of the enum and of the entry before the initialiser
val order = StringBuilder()
enum class Ordered {
    A { init { mark("entry") }; override val z = mark("z"); var n = 0; var k = 3; override fun put() { n = 7; k = 8 }; override fun get() = n * 10 + k };
    init { mark("enum"); put() }
    abstract val z: Int
    open fun put() {}
    open fun get() = 0
}
fun mark(s: String): Int { order.append(s).append(' '); return order.length }

// a value that reads what an `init` block of an earlier entry has made
enum class Late {
    A { init { mark("late") }; override val v: Int = mark("a") },
    B { override val v: Int = A.v * 2 };
    abstract val v: Int
}

val early = Part.NAMED.t
val earlyList = Part.LIST.list

class Outer { enum class Inner { X }; class Mid { enum class Deep { X } }; object O { enum class InObject { X } } }
interface I { enum class E { X } }
enum class Top { X }
fun message(f: () -> Unit) { try { f(); println("no exception") } catch (e: IllegalArgumentException) { println(e.message) } }

fun main() {
    println(early)
    println(earlyList)
    println(Part.ONCE.t == Part.ONCE.t)
    println(Part.GETTER.t + Part.GETTER.t)
    Part.LIST.list.add(3)
    println(Part.LIST.list)
    for (p in Part.entries) if (p != Part.ONCE) println(p.show())
    println("${Shop.X.id} ${Shop.X.id} ${Shop.Y.id} ${Shop.Z.id}")
    println(evaluated)
    println(Kept.ONLY.f(4))
    println(Kept.ONLY.box === Kept.ONLY.box)
    println("${Self.ONE.v} ${Self.ONE.g()}")
    println("${Ordered.A.z} ${Ordered.A.z} ${Ordered.A.get()}")
    println(order.toString().startsWith("enum entry z "))
    println(Late.B.v == Late.A.v * 2 && Late.A.v > 0)
    message { Outer.Inner.valueOf("Y") }
    message { Outer.Mid.Deep.valueOf("Y") }
    message { Outer.O.InObject.valueOf("Y") }
    message { I.E.valueOf("") }
    message { Top.valueOf("x") }
    message { Outer.Inner.valueOf("X") }
}
