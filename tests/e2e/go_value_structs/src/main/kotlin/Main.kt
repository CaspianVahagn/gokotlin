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
    more()
}

fun more() {
    val key = Key()
    key.code = "k1"
    val tick = Tick()
    tick.n = 5
    val rune = Rune()
    rune.r = "q"
    // a struct that is passed to an empty interface is the value, as Go code sends it; a struct with a pointer-receiver method stays the pointer
    println(describe(key))
    println(describe(tick))
    println(describe(rune))
    val maybe: Key? = if (key.code == "k1") null else key
    println(describe(maybe))
    val some: Key? = key
    println(describe(some))
    println(describe(Custom("c")))
    println(describe(pass(key)))
    // a list of Msg into a []Msg parameter, a func type that returns a Msg or a list of them
    val msgs: List<Msg> = listOf(key, tick, rune, "s")
    println(names(msgs))
    val cmd: () -> Msg = { key }
    println(run(cmd))
    println(run { tick })
    println(batch { listOf(key, rune) })
    val keys: List<Key> = listOf(key, key)
    println(names(keys))
    val anys: List<Any> = listOf(key, "t")
    println(names(anys))
    // a field of an empty interface type
    val h = Holder()
    h.last = key
    println(h.say())
}
