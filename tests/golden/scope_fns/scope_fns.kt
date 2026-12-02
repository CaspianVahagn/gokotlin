fun main() {
    val n = 5.let { it * 2 }
    println(n)
    val s = "a".also { println(it) }
    println(s)
    val t = "b".apply { println("apply") }
    println(t)
    val r = "xyz".run { this }
    println(r)
    val w = with("q") { this + "!" }
    println(w)
    val u = run { 7 + 1 }
    println(u)
    println(7.takeIf { it > 5 })
    println(7.takeIf { it > 10 })
    println(7.takeUnless { it > 10 })
    println("kt".takeIf { it.length > 5 } ?: "short")
}
