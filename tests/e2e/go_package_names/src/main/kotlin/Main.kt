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

// P-104: a class that implements a Go interface with a defined func type (`Cmd`) in its methods; `null` is the nil command
class Counter(var n: Int) : Program {
    override fun init(): Cmd = { newMsg("start")!! }
    override fun update(msg: Msg): Pair<Program?, Cmd?> {
        n++
        return if (n < 3) Pair(this, null) else Pair(this, { quit()!! })
    }
    override fun show(): String = "n=" + n
}

// a nil command is `null`: the stub types the result of `Init` and the second value of `Update` as `Cmd?`
class Idle : Program {
    override fun init(): Cmd? = null
    override fun update(msg: Msg): Pair<Program?, Cmd?> = Pair(this, { msg })
    override fun show(): String = "idle"
}

// P-113: other shapes of a pair result: `to`, a helper that returns the pair, `when`
class Shapes(var n: Int) : Program {
    private fun both(m: Msg): Pair<Program?, Cmd?> = Pair(this, { m })
    override fun init(): Cmd? = null
    override fun update(msg: Msg): Pair<Program?, Cmd?> {
        n++
        return when {
            n == 1 -> this to null
            n == 2 -> both(msg)
            else -> Pair(Idle(), null)
        }
    }
    override fun show(): String = "shapes " + n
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
    println(drive(Counter(0), newMsg("a")!!, newMsg("b")!!, newMsg("c")!!))
    println(drive(Idle(), newMsg("x")!!))

    // P-106: typed constants of a named float (`Position`) and of a named integer with iota flags (`Mod`); Go keeps the type
    println(align(Left, "ab") + "|" + align(Center, "ab") + "|" + align(Right, "ab"))
    println(Left == Right)
    println(Center > Left)
    println(align(Center + Position(0.25), "ab") + "|" + align(Center * 0.5, "ab"))
    println((Right - Center).toDouble())
    println(mods(ModShift or ModCtrl) + " " + mods(ModAlt))

    // P-113: Go calls the member with its own results; Kotlin gets the Pair back
    println(drive(Shapes(0), newMsg("p")!!, newMsg("q")!!, newMsg("r")!!))
    val shapes = Shapes(5)
    val (next, cmd) = shapes.update(newMsg("k")!!)
    println(next!!.show() + " " + (cmd == null) + " " + shapes.update(newMsg("l")!!).first!!.show())
}
