// P-851: objects in the constructors of an enum: each entry runs a copy of the code, with its own values
interface R { fun read(): Int }

// each enum has a list of its own: Go runs the constructors of all enums at the start of the program (docs/dialect.md)
val blocks = ArrayList<R>()
val values = ArrayList<R>()
val forms = ArrayList<R>()

// two blocks with a local of the same name, with and without an object
enum class Blocks(val a: Int) {
    P(1), Q(2);

    init { val s = a + 1; blocks.add(object : R { override fun read() = s }) }
    init { val s = a + 2; blocks.add(object : R { override fun read() = s }) }
    init { val s = a + 3; println("block $s") }
}

// the object reads a parameter of the constructor, a property and the ordinal
enum class Values(a: Int, val b: Int) {
    P(1, 5), Q(2, 6);

    val x: R = object : R { override fun read() = a + 1 }
    val y: R = object : R { override fun read() = ordinal * 10 + b }
    init { values.add(object : R { override fun read() = a * 100 + b }) }
}

// a lambda as an argument, names that Go does not have, an object in an object, a `var`, a loop, a local function
enum class Forms(val a: Int, val g: () -> R) {
    P(1, { val len = 5; val type = 6; object : R { override fun read() = len * 10 + type } }),
    Q(2, { val len = 7; val type = 8; object : R { override fun read() = len * 10 + type } });

    init {
        val type = a + 1
        val s = type
        forms.add(object : R {
            val inner = object : R { override fun read() = s + ordinal }
            override fun read() = inner.read() * 100 + type + a
        })
    }
    init {
        var s = a + 2
        forms.add(object : R { override fun read() = s + ordinal })
        s += 10
        for (s in 1..2) forms.add(object : R { override fun read() = s })
    }
    init {
        fun q() = a * 1000
        forms.add(object : R { override fun read() = q() })
    }
    val h: () -> R = { val type = a; object : R { override fun read() = type + 1 } }
}

// arguments of an entry with and without a body
enum class Arguments(val g: (Int) -> Int, val r: R) {
    P({ type -> var n = 0; for (x in 1..type) { val type = x; n += type }; n }, object : R { override fun read() = 4 }),
    Q({ val type = it; type + 1 }, run { val type = 7; object : R { override fun read() = type } }) { override fun f() = 2 },
    S({ x -> var n = 0; for (x in 1..x) n += x; n }, run { val len = 9; object : R { override fun read() = len } });

    open fun f() = 1
}

// the body of an entry
enum class Bodies(val a: Int) {
    P(1) {
        val x: R
        init { val s = a + 1; x = object : R { override fun read() = s } }
        val y: R
        init { val s = a + 2; y = object : R { override fun read() = s } }
        override fun go() = x.read() * 10 + y.read()
    },
    Q(2) {
        val z: R = run { val s = 5; object : R { override fun read() = s } }
        override fun go() = z.read()
    };

    abstract fun go(): Int
}

// the object made in a function of the program
fun plus(s: Int): R = object : R { override fun read() = s }

enum class Function(val a: Int) {
    P(1), Q(2);

    val x: R = plus(a + 1)
}

fun main() {
    println(Blocks.P)
    println(blocks.map { it.read() })
    for (e in Values.entries) println("$e ${e.x.read()} ${e.y.read()}")
    println(values.map { it.read() })
    for (e in Forms.entries) println("$e ${e.g().read()} ${e.h().read()}")
    println(forms.map { it.read() })
    for (e in Arguments.entries) println("$e ${e.g(4)} ${e.r.read()} ${e.f()}")
    for (e in Bodies.entries) println("$e ${e.go()}")
    for (e in Function.entries) println("$e ${e.x.read()}")
}
