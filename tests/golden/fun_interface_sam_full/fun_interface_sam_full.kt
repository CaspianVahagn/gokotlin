fun interface Check {
    fun ok(x: Int): Boolean
    fun not(x: Int): Boolean = !ok(x)
    val name: String
        get() = "check"
}

interface Described {
    fun describe(): String = "described"
}

fun interface Handler : Described {
    fun handle(s: String): String
    fun twice(s: String): String = handle(handle(s))
}

fun interface Runner {
    fun run(x: Int): Int
}

fun interface Doubler : Runner {
    fun twiceRun(x: Int): Int = run(run(x))
}

fun interface Mapper<T> {
    fun map(x: T): T
    fun twice(x: T): T = map(map(x))
}

class Upper : Handler {
    override fun handle(s: String): String = s.uppercase()
    override fun describe(): String = "upper"
}

fun apply(h: Handler, s: String): String = h.twice(s) + "/" + h.describe()

fun main() {
    val even = Check { it % 2 == 0 }
    println(even.ok(2))
    println(even.not(2))
    println(even.name)

    val exclaim = Handler { it + "!" }
    println(exclaim.handle("a"))
    println(exclaim.twice("a"))
    println(exclaim.describe())
    println(apply(exclaim, "x"))
    println(apply(Upper(), "x"))

    val d = Doubler { it * 3 }
    println(d.run(2))
    println(d.twiceRun(2))

    val inc = Mapper<Int> { it + 1 }
    println(inc.twice(5))
    val wrap = Mapper<String> { "[" + it + "]" }
    println(wrap.twice("s"))
}
