import go.example.com.events.*

class Custom(val text: String)

fun classify(m: Msg): String = when (m) {
    is Key -> "Key " + m.code
    is Tick -> "Tick " + m.n
    is Rune -> "Rune " + m.r
    is String -> "String " + m
    is Int -> "Int " + m
    else -> "other"
}

fun main() {
    for (m in messages()) println(classify(m))
    // `is`, `as` and `as?` outside of a `when`
    val k = newKey("z")!!
    if (k is Key) println("is Key " + k.code)
    if (k !is Tick) println("not Tick")
    println((k as Key).code)
    val again: Any = k
    println((again as? Tick)?.n)
    println((again as? Key)?.code)
    // Go sees the same dynamic types: a Go class goes where Msg is expected, as an Any does
    val direct = Key()
    direct.code = "direct"
    println(describe(direct))
    val seven = Tick()
    seven.n = 7
    println(describe(seven))
    val r = Rune()
    r.r = "r"
    println(describe(r))
    val nine = Tick()
    nine.n = 9
    val any: Any = nine
    println(describe(any))
    val three = Tick()
    three.n = 3
    println(describe(pass(three)))
    println(classify(Custom("c")))
}
