import go.sort.StringSlice

// P-799: `add` where only a copy of the Go slice would grow

class Names(val s: StringSlice, var current: StringSlice) {
    fun replace(): String { current = StringSlice(); return "r" }
    val computed: StringSlice get() = StringSlice(listOf("x"))
}

fun parameter(s: StringSlice) {
    s.add("x")
}

fun nullable(s: StringSlice?) {
    s?.add("x")
}

fun StringSlice.receiver() {
    add("x")
}

fun made(): StringSlice = StringSlice()

fun main() {
    val a = StringSlice()
    val b = a
    b.add("x")
    made().add("x")
    StringSlice().add("x")
    val all = listOf(a, b)
    all[0].add("x")
    for (s in all) s.add("x")
    all.forEach { it.add("x") }
    val n = Names(a, a)
    n.computed.add("x")
    all.firstOrNull()?.add("x")
    with(n.current) {
        add("x")
        add(n.replace())
    }
    parameter(a)
    a.receiver()
}
