// P-879, P-880: `viaSub` leads back to itself: the companion of Sub starts that of Base, whose init block calls it
var ready = false

open class Base {
    companion object {
        init {
            println("Base")
            if (ready) println(viaSub())
        }
    }
}

class Sub : Base() {
    companion object {
        val xs = listOf(1, 2)
    }
}

val viaSub: () -> Int = { Sub.xs.size }

fun main() {
    println("main")
    println(viaSub())
}
