// P-882: `by lazy` in an enum class: a Lazy per entry, also one that reads the same property of another entry.
interface Named { val title: String }
enum class E(val n: Int, val f: (Int) -> Int) : Named {
    A(1, { it + 1 }), B(2, { it * 2 }) { override fun extra() = "B!" }, C(3, { it });
    val m by lazy { println("m $name"); n * 10 }
    override val title by lazy { "$name-$m" }
    val label: String by lazy { if (this == A) "a" else A.label + "+" + name.lowercase() }
    val viaParam by lazy { f(n) }
    val l2 by lazy { n + 100 }
    private val secret by lazy { listOf(n, m) }
    fun secretSize() = secret.size + secret.sum()
    open fun extra() = "x"
    val ex by lazy { extra() + ordinal }
    companion object { val byTitle by lazy { entries.associateBy { it.title } }; val first = A.label }
}
enum class Single { ONLY; val self: Single by lazy { ONLY } ; val next: Int by lazy { step(5) } 
    fun step(k: Int): Int = if (k == 0) 1 else if (k > 90) next else step(k - 1) + 1 }
// the field behind a getter is the table of the entry
enum class Doubled { A, B; val x = ordinal + 5
    get() = field * 2
    fun next() = x + 1 }
enum class Empty { ; val x by lazy { 1 } }
val atStart = Single.ONLY.next
val t: Named = E.C
fun main() {
    println("start"); for (e in E.entries) { println(e.m); println(e.m); println(e.title); println(e.label); println(e.viaParam); println(e.l2); println(e.secretSize()); println(e.ex) }
    println(E.byTitle.keys.sorted()); println(E.first); println(Single.ONLY.self); println(atStart); println(t.title); println(Empty.entries.size)
    println(E.valueOf("B").label); println(Doubled.A.x); println(Doubled.B.next())
}
