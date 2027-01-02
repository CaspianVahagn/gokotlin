// export mode, P-887: the variants of `@GoOverloads` fill in defaults that have an effect and call a companion; a constructor of a class whose companion runs code
import gokotlin.GoOverloads

fun log(s: String): Int {
    println("arg $s")
    return s.length
}

class Scale {
    companion object {
        init {
            println("START Scale")
        }

        fun by(n: Int, factor: Int = log("factor")): Int = n * factor
    }
}

@GoOverloads
fun size(n: Int, scaled: Int = Scale.by(log("argument"))): Int = n + scaled

@GoOverloads
fun twice(n: Int, a: Int = Scale.by(Scale.by(n, 1)), b: Int = Scale.by(a, 2)): Int = a + b

class Config @GoOverloads constructor(val name: String, val port: Int = log("port")) {
    companion object {
        init {
            println("START Config")
        }

        fun of(name: String, port: Int = log("port of")): Config = Config(name, port)
    }
}

fun main() {
    println(size(1))
    println(twice(3))
    println(Config("a").port)
    println(Config.of("b").port)
}
