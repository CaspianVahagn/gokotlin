import go.example.com.clock_go.v2.*
import go.example.com.tui_go.*

// a Kotlin class that implements a Go interface of a package whose name differs from its import path: the qualifier is written in the Go signature and in the assertion
class Greeting(val who: String) : Model {
    override fun view(): String = "hello " + who
}

class Twos : Ticker {
    var n = 0
    override fun tick(): Int {
        n += 2
        return n
    }
}

fun main() {
    println(render(Greeting("go")))
    println(render(newBanner("banner")!!))
    println(count(Twos()))
    println(count(Step()))
    val step = Step()
    step.by = 5
    println(count(step))
    val model: Model = newBanner("typed")!!
    println(model.view())
}
