// P-875: the class of the object is in the type of the lambda, which cannot become another one
interface R { fun r(): Int }
class C {
    val app = mutableListOf(object : R { override fun r() = 15 }).apply { add(this[0]) }
}
fun main() { println(C().app.size) }
