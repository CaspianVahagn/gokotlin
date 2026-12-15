// P-321: a secondary constructor whose this(...) argument needs statements (P-317) runs the primary constructor's init blocks and property initialisers

// the snippet of the ticket: a plain parameter read by an init block
enum class Tag(label: String) {
    A(listOf("x", "y"));

    init {
        println("init $label")
    }

    constructor(parts: List<String>) : this(parts.joinToString("+"))
}

var calls = 0

fun next(): Int {
    calls++
    println("next $calls")
    return calls * 10
}

// properties set by the primary, a body property, two arguments (one with an effect, evaluated once), a secondary body and plain entries next to computed ones
enum class Label(val n: Int, val text: String) {
    PLAIN(1, "plain"),
    JOINED(listOf("p", "q", "r")),
    EMPTY(emptyList()),
    CHAINED("a-b");

    val shout = text.uppercase() + "!"

    init {
        println("label $n $text")
    }

    constructor(parts: List<String>) : this(next(), parts.joinToString("-")) {
        println("secondary ${parts.size}")
    }

    // a chain: this(...) with statements into a secondary constructor that has them too
    constructor(spec: String) : this(spec.split("-").map { it.uppercase() })
}

fun main() {
    println(Tag.A.name)
    for (l in Label.entries) println("${l.name} ${l.n} ${l.text} ${l.shout}")
    println("calls $calls")
}
