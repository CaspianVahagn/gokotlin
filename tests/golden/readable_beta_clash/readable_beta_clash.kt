// P-141 (Q485): a lambda that is called once in place is its body there even when a name it declares is also declared elsewhere in the function.
inline fun twice(f: () -> Int): Int = f() + f()

inline fun wrap(noinline mw: (String, Int) -> String, s: String): () -> String {
    return { mw(s, 2) }
}

fun main() {
    val x = "outer"
    val t = 10
    val h = wrap({ s, n ->
        val x = s.repeat(n)
        val t = x.length
        "$x/$t"
    }, "ab")
    println(h())
    println("$x $t")
}
