interface Base {
    fun greet(): String
    fun twice(): String = greet() + greet()
}

class Impl(val tag: String) : Base {
    override fun greet() = "hi " + tag
}

// greet is overridden here; twice is forwarded to the delegate, not to this.greet
class Wrap(b: Base) : Base by b {
    override fun greet() = "wrap"
}

// every member is forwarded
class Plain(b: Base) : Base by b

class Counter {
    val v: Int by lazy {
        println("init")
        42
    }
}

object Config {
    val level: Int by lazy {
        println("config")
        3
    }
}

fun main() {
    val w = Wrap(Impl("a"))
    println(w.greet())
    println(w.twice())
    val p = Plain(Impl("b"))
    println(p.greet())
    println(p.twice())
    val c = Counter()
    println("before")
    println(c.v)
    println(c.v)
    println(Config.level)
    println(Config.level)
}
