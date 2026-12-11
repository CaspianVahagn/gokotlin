interface Api {
    fun get(): Int
}

// P-240 (GK-069): a local class is one error, at its declaration; its constructor calls, members, type and casts are not reported as well
fun denied(): Int {
    class Denied(val v: Int) : Api {
        override fun get() = v
    }
    val d = Denied(3)
    val apis: List<Api> = listOf(d)
    val other: Any = d
    return d.v + apis[0].get() + (if (other is Denied) other.get() else 0)
}

fun main() {
    println(denied())
}
