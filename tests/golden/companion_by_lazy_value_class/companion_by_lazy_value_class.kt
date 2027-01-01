// P-871: `by lazy` of a value class in a companion object, also one with several properties and a nullable one
value class Id(val n: Int)
value class Pt(val x: Int, val y: String)
class C {
    companion object {
        val id by lazy { println("id"); Id(1) }
        val pt by lazy { println("pt"); Pt(1, "a") }
        val none: Pt? by lazy { null }
        val some: Pt? by lazy { Pt(2, "b") }
        private val own by lazy { Pt(id.n + 2, pt.y) }
        fun own() = own
    }
}
class L {
    companion object {
        init { println("init") }
        val pt by lazy { println("pt"); Pt(4, "d") }
    }
}
fun main() {
    println("start")
    println(C.id); println(C.id.n)
    println(C.pt); println(C.pt.x); println(C.pt == Pt(1, "a"))
    println(C.none); println(C.none?.x); println(C.some); println(C.some?.y)
    println(C.own())
    println(L.pt.y); println(L.pt)
}
