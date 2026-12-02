open class Base(val name: String) {
    open fun Int.f(): String = name + " base " + this

    fun call(): String = 3.f()

    open val Int.label: String
        get() = "L" + this
    fun labelOf(): String = 4.label
}

class Derived : Base("d") {
    override fun Int.f(): String = "derived " + this
    override val Int.label: String
        get() = "D" + this
}

interface Fmt {
    fun Int.g(): String = "default " + this
    fun use(): String = 5.g()
}

class Plain : Fmt

class Custom : Fmt {
    override fun Int.g(): String = "custom " + this
}

class Holder(val k: Int) {
    val String.tagged: String
        get() = this + "#" + k
    var Int.scaled: Int
        get() = this * k
        set(v) { println("set " + v) }

    fun run(): String {
        val a = 2.scaled
        3.scaled = a
        return "x".tagged
    }
}

enum class Color(val tag: String) {
    RED("r"), GREEN("g");

    fun String.wrap(): String = tag + "(" + this + ")"

    fun show(s: String): String = s.wrap()
}

fun main() {
    val b: Base = Base("b")
    val d: Base = Derived()
    println(b.call())
    println(d.call())
    println(b.labelOf())
    println(d.labelOf())
    println(Plain().use())
    println(Custom().use())
    val fmt: Fmt = Custom()
    println(fmt.use())
    println(Holder(10).run())
    println(Color.GREEN.show("z"))
}
