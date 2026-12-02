// a resource that logs its close
class Res(val name: String) : Closeable {
    override fun close() {
        println("close " + name)
    }
}

// Q143: the non-Unit result of an inlined function is discarded at statement level
fun discarded() {
    Res("b").use { r ->
        println("using " + r.name)
        0
    }
    println("after discarded")
}

// Q143 inside a try: the discarded result of the block is no value of the try
fun discardedInTry() {
    try {
        Res("e").use { r ->
            println("using " + r.name)
            0
        }
    } catch (e: IllegalStateException) {
        println("caught " + e.message)
    }
}

// Q144: a block that always throws, inside try: the return after it must not be emitted
fun neverCompletes(): Int {
    try {
        Res("c").use { r -> throw IllegalStateException("never " + r.name) }
    } catch (e: IllegalStateException) {
        println("caught " + e.message)
    }
    return 6
}

// Q144: a return inside a use block typed Nothing, followed by a return
fun returnInside(): Int {
    Res("d").use { r ->
        println("in " + r.name)
        return 5
    }
    return 6
}

fun main() {
    discarded()
    discardedInTry()
    println("neverCompletes " + neverCompletes())
    println("returnInside " + returnInside())
}
