class H(val a: Array<String>?)
fun f(x: Array<String>?, y: Array<out Int>?, z: Array<Array<Int>>?, h: H) {
    println(x?.isEmpty())
    println(x?.isNotEmpty())
    println(y?.isEmpty())
    println(z?.isNotEmpty())
    println(h.a?.isEmpty())
    println(x?.isEmpty() ?: true)
    if (x?.isNotEmpty() == true) println(x.size)
    println(x?.run { isEmpty() })
    if (x != null && x.isEmpty()) println("empty")
}
fun <T> g(x: Array<T>?) { println(x?.isEmpty()); println(x?.size) }
fun main() {
    f(arrayOf("a"), arrayOf(), arrayOf(arrayOf(1)), H(arrayOf()))
    f(null, null, null, H(null))
    f(arrayOf(), null, arrayOf(), H(null))
    g(arrayOf(1)); g<Int>(null)
}
