// P-721: `==` of two ranges over the same bounds is `true` (`go vet` rejects `1 > n && 1 > n`); effects still run once each, in order
var c = 0
fun g(x: Int): Int { c++; println("g$x"); return x }

fun f(n: Int) {
    val r = 1..n
    println(r == 1..n)
    println(r != 1..n)
    println(r == r)
    println(r.equals(r))
    println((1..n) == (1..n))
    println((n..1) == (n..1))
    println((1 until n) == (1 until n))
    println((n downTo 1) == (n downTo 1))
    println((1..n step 2) == (1..n step 2))
    println((n downTo 1 step 3) == (n downTo 1 step 3))
    println((1..n).reversed() == (1..n).reversed())
    println((1..n) == (1 until n + 1))
    println((1..n) != (2..n))
    println((1..n) == (1..5))
    println((1..5) == (1..5))
    println((5..1) == (5..1))
    println(('a'..'c') == ('a'..'c'))
    println((1L..n) == (1L..n))
    println((g(1)..g(n)) == (g(1)..g(n)))
    println((g(n)..g(1)) != (g(n)..g(1)))
    val s = g(1)..g(n)
    println(s == s)
    println(s == g(1)..n)
}

fun h(xs: List<Int>, s: String, a: IntArray) {
    println(xs.indices == xs.indices)
    println(s.indices == s.indices)
    println(a.indices != a.indices)
    val r = xs.indices
    println(r == xs.indices)
}

// one bound twice, another side of other bounds, and constants that `go vet` would call `suspect and`
fun once(n: Int) {
    var m = n
    val r = m..m
    m++
    println(r == r)
    println((n..n) == (n..n))
    val k = 3
    println((n downTo 1) == (k..k))
    println((n..n) == (1..2))
    println((1..2) != (n..n))
    println((n..n) == (k..k))
    println((1..n) == (1..n step 2))
    println(('a'..'c') == ('a' until 'd'))
    println((1..n.toLong()) == (1L..n))
}

fun unread() {
    val n = 5
    println((1..n) == (1..n))
}

fun main() {
    once(1); once(5)
    unread()
    f(3); f(0); f(-2)
    h(listOf(1), "ab", IntArray(0))
    h(listOf(), "", IntArray(2))
}
