// P-323: the arguments of an enum entry may be any expression; those that need statements are evaluated once, in Kotlin's order, into package variables of the entry

var calls = 0

fun next(tag: String): Int {
    calls++
    println("next $tag $calls")
    return calls
}

// the snippet of the ticket: a plain entry whose argument is an inlined stdlib call
enum class Joined(val s: String) {
    A(listOf("x", "y").joinToString("+")),
    B("plain");
}

// an entry with a body that overrides an abstract member
enum class Op(val sym: String) {
    ADD(listOf("+", "+").joinToString("")) {
        override fun apply(a: Int, b: Int) = a + b
    },
    SUB("-") {
        override fun apply(a: Int, b: Int) = a - b
    };

    abstract fun apply(a: Int, b: Int): Int
}

// computed and plain arguments mixed, effects once per entry in entry order and left to right, a parameter that is no property read by an init block,
// an inline map, an if and a when as arguments, entries with a body among them (one whose arguments need no statements but run code)
enum class Mixed(val n: Int, val text: String, flag: Boolean) {
    FIRST(next("first.n"), listOf("a", "b").map { it.uppercase() }.joinToString("-"), true),
    SECOND(2, "two", next("second.flag") > 0),
    THIRD(next("third.n"), if (calls > 2) "many" else "few", false) {
        override fun describe() = "third $text"
    },
    FOURTH(4, when (calls) { 0 -> "none"; 3 -> "three"; else -> "other" }, calls == 3),
    FIFTH(next("fifth.n"), "five", true) {
        override fun describe() = "fifth $n"
    },
    PLAIN(5, "plain", false);

    val twice = n * 2

    init {
        println("init $name $n $text $flag")
    }

    open fun describe() = "$name $text"
}

// an argument that reads the entries declared before it
enum class Chain(val label: String) {
    A("a"),
    B("b"),
    ALL(listOf(A, B).joinToString("|") { it.name.lowercase() });
}

// named arguments in another order: evaluated as written (b first)
enum class Named(val a: Int, val b: Int) {
    X(b = next("x.b"), a = next("x.a"));
}

// an entry's computed argument into a secondary constructor, which delegates with a computed this(...) argument too (P-321)
enum class Unit2(val label: String, val size: Int) {
    KB(listOf("k", "b").map { it + "!" });

    constructor(parts: List<String>) : this(parts.joinToString(""), parts.size)
}

fun main() {
    for (j in Joined.entries) println("${j.name} ${j.s}")
    for (o in Op.entries) println("${o.name} ${o.sym} ${o.apply(3, 2)}")
    for (m in Mixed.entries) println("${m.n} ${m.text} ${m.twice} ${m.describe()}")
    println(Chain.ALL.label)
    println("${Named.X.a} ${Named.X.b}")
    println("${Unit2.KB.label} ${Unit2.KB.size}")
    println("calls $calls")
}
