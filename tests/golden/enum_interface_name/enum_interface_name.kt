interface Named { val name: String; val ordinal: Int }
enum class Impl : Named { I, J }
interface N2 { val name: String }
interface N3 : N2
enum class K : N3 { K1; fun f() = 1 }
enum class Loud : Named {
    L;
    override fun toString() = "loud $name"
}
interface Generic<T> { val name: T }
enum class G : Generic<String> { G1 }
fun show(n: Named) = n.name + n.ordinal
fun <T> first(g: Generic<T>) = g.name
fun main() {
    println(show(Impl.J))
    val n: Named = Impl.I
    println(n.name)
    println(listOf<Named>(Impl.I, Impl.J).map { it.name + it.ordinal })
    val k: N2 = K.K1
    println(k.name)
    println(Impl.I.name + " " + Impl.J.ordinal)
    println(show(Loud.L))
    println(Loud.L)
    println(first(G.G1))
}
