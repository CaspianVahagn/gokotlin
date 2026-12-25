// P-508: a function `var` (local, captured, a property, `lateinit`, nullable, an element) converted to a wider function type keeps the function of that moment; it is evaluated once.
open class Animal(val n: String)
class Dog(n: String) : Animal(n)
class Box(var f: () -> Dog) { lateinit var l: () -> Dog; var o: (() -> Dog)? = null; fun cap(): () -> Animal = f }
var top: () -> Dog = { Dog("t1") }
var made = 0
fun make(): () -> Dog { made++; val k = made; return { Dog("m$k") } }
fun viaParam(p: () -> Dog): () -> Animal = p
fun show(g: () -> Animal) = println(g().n)
fun interface Same<T> { fun ok(x: T?): Boolean }
fun main() {
    var f: () -> Dog = { Dog("a") }
    val g: () -> Animal = f
    f = { Dog("b") }
    println(g().n); println(f().n)

    var c: () -> Dog = { Dog("c1") }
    val set = { c = { Dog("c2") } }
    val h: () -> Animal = c
    set(); println(h().n)
    val inner = { val w: () -> Animal = c; c = { Dog("c3") }; w }
    println(inner()().n)

    val b = Box { Dog("p1") }
    val p: () -> Animal = b.f; val q = b.cap()
    b.f = { Dog("p2") }; println(p().n + q().n)
    b.l = { Dog("l1") }; val l: () -> Animal = b.l; b.l = { Dog("l2") }; println(l().n)
    val t: () -> Animal = top; top = { Dog("t2") }; println(t().n)

    var n: (() -> Dog)? = { Dog("n1") }
    val m: (() -> Animal)? = n; n = null; println(m?.invoke()?.n)
    val z: (() -> Animal)? = n; println(z == null)
    if (n == null) n = { Dog("n2") }
    val nn: () -> Animal = n; n = null; println(nn().n)

    val fs = mutableListOf<() -> Dog>({ Dog("e1") })
    val e: () -> Animal = fs[0]; fs[0] = { Dog("e2") }; println(e().n)
    val all = ArrayList<() -> Animal>()
    var cur: () -> Dog = { Dog("i0") }
    for (i in 1..3) { all.add(cur); cur = { Dog("i$i") } }
    println(all.map { it().n })

    val o: () -> Animal = make(); println(o().n + o().n + made)
    show(viaParam(f)); show(f)
    var up: (Animal) -> String = { "1" + it.n }
    val down: (Dog) -> Any = up; up = { "2" + it.n }; println(down(Dog("x")))
    val p1: (Animal, Animal) -> String = { x, y -> x.n + y.n }
    val d1: (Dog, Dog) -> Any = p1; println(d1(Dog("y"), Dog("z")))
    lateinit var ll: () -> Dog
    ll = { Dog("q1") }; val lw: () -> Animal = ll; ll = { Dog("q2") }; println(lw().n)
    var u: () -> Unit = { println("u1") }; val ua: () -> Any = u; u = { println("u2") }; println(ua())
    val pr: Pair<() -> Animal, Int> = Pair(f, 1); f = { Dog("zz") }; println(pr.first().n)
    val li: List<() -> Animal> = listOf(f, f); f = { Dog("yy") }; println(li[0]().n)
    val p0: (String?) -> Boolean = { it == null }; val sm = Same<String>(p0); println(sm.ok(null))
}
