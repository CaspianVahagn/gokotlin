import gokotlin.GoName

interface Mod {
    fun apply(x: Int): Int
    fun twice(x: Int): Int = apply(apply(x))

    companion object : Mod {
        const val NONE_NAME = "none"
        var uses = 0
        val registry = mutableListOf<String>()

        override fun apply(x: Int): Int {
            uses++
            return x
        }

        fun named(name: String): Mod {
            registry.add(name)
            return Doubler(name.length)
        }

        @JvmStatic
        fun count(): Int = uses
    }
}

class Doubler(val by: Int) : Mod {
    override fun apply(x: Int) = x * by
}

interface Plain {
    fun id(): String

    companion object {
        fun of(s: String): Plain = object : Plain {
            override fun id() = s
        }
        @GoName("MakeDefault")
        fun default(): Plain = of("default")
    }
}

fun run(m: Mod, x: Int): Int = m.twice(x)

fun main() {
    println(Mod.apply(3))
    println(run(Mod.Companion, 5))
    println(run(Mod.named("abc"), 5))
    val m: Mod = Mod
    println(m.twice(7))
    println(Mod.NONE_NAME)
    println(Mod.count())
    println(Mod.registry)
    println(Plain.of("x").id())
    println(Plain.default().id())
    val any: Any = Mod
    println(any is Mod)
}
