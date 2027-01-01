// P-879: a property that an `init()` sets keeps its place among the initialisers that run code: the later ones of the file are set there too.
fun log(s: String): Int { println(s); return s.length }
val a = log("a")
val f: (Int) -> Int = { if (it == 0) 0 else 1 + again(it - 1) }
fun again(n: Int): Int = f(n)
val b = log("bb")
val c = f(log("ccc"))
val d = log("dddd")
val reg = mutableListOf<Int>()
val e1 = reg.add(f(5))
val e2 = reg.size
val pure = listOf(1, 2)
fun main() { println("main"); println(listOf(a, b, c, d)); println(e1); println(e2); println(pure) }
