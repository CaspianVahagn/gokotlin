// P-355: every enum entry argument is evaluated exactly once, entries in declaration order and arguments left to right, also in an enum where no
// argument needs statements: an entry whose arguments run code holds them in package variables of the entry, pure arguments stay in the tables

var calls = 0

fun tick(tag: String): String {
    calls++
    println("tick $tag $calls")
    return "$tag#$calls"
}

// one parameter read by two properties and an init block: tick runs once for A
enum class Dup(x: String) {
    A(tick("dup"));

    val a = x
    val b = x

    init {
        println("init $name $x")
    }
}

// two properties from effectful arguments over several entries: a1, a2, b1, b2 (all arguments of an entry first)
enum class Pair2(val first: String, val second: String) {
    A(tick("a1"), tick("a2")),
    B(tick("b1"), tick("b2")),
    C("c1", "c2");
}

// an entry with a body among entries with effects, a pure entry in between
enum class Shape(val label: String, val sides: Int) {
    TRIANGLE(tick("triangle"), 3) {
        override fun describe() = "$label has $sides sides"
    },
    SQUARE("square", 4),
    PENTAGON(tick("pentagon"), 5) {
        override fun describe() = "$label is big"
    };

    val shout = label.uppercase()

    open fun describe() = "$label: $sides"
}

// a default with an effect: evaluated once for each entry that omits it
enum class Def(val s: String, val extra: String = tick("default")) {
    A("a"),
    B("b", "given"),
    C("c");
}

// a property initialiser that reads what the arguments changed: the arguments come first
enum class Seen(val s: String) {
    ONLY(tick("seen"));

    val at = calls
}

// a secondary constructor whose this(...) argument runs code, read through a parameter that is no property; its pure argument stays in the table
enum class Sec(x: String, val size: Int) {
    Z("z", 1L),
    W("w", 2L);

    val p = x
    val q = x

    init {
        println("init $name $x")
    }

    constructor(s: String, n: Long) : this(tick(s + n), n.toInt() * 10)
}

// an entry whose argument runs code next to one that reads a property of an earlier entry: only the first is a variable
enum class Cross(val a: String, val b: String) {
    A("a", "b"),
    B(tick("cross"), A.a + "!");
}

// arguments that run code and read properties of earlier entries: the entry's value is read directly (a constant, or the entry's variable), not its table,
// which holds this argument (Go would reject the cycle)
enum class Resolved(val a: String, val b: String) {
    A("a", "b" + 1),
    B(tick("r1") + A.a, tick("r2") + A.b),
    C(tick("r3") + B.a, "c");
}

// only pure arguments (constants, operators, a lambda, a function reference): the tables hold them, as before
enum class Color(val rgb: Int, val hex: String, val mix: (Int) -> Int) {
    RED(0xff0000, "#" + "ff0000", { it / 2 }),
    GREEN(0x00ff00, "#00ff00", ::half);

    val dark = rgb / 2
}

fun half(x: Int) = x / 2

fun main() {
    println("main $calls")
    println("${Dup.A.a} ${Dup.A.b}")
    for (p in Pair2.entries) println("${p.name} ${p.first} ${p.second}")
    for (s in Shape.entries) println("${s.name} ${s.shout} ${s.describe()}")
    for (d in Def.entries) println("${d.name} ${d.s} ${d.extra}")
    println("${Seen.ONLY.s} ${Seen.ONLY.at}")
    for (s in Sec.entries) println("${s.name} ${s.p} ${s.q} ${s.size}")
    for (c in Cross.entries) println("${c.name} ${c.a} ${c.b}")
    for (r in Resolved.entries) println("${r.name} ${r.a} ${r.b}")
    for (c in Color.entries) println("${c.name} ${c.rgb} ${c.hex} ${c.dark} ${c.mix(c.rgb)}")
    println("calls $calls")
}
