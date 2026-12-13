import go.sync.Mutex
import go.time.now

// P-272: a `finally` that calls a method without arguments on a `val` or a parameter is `defer g.Leave()`: Go evaluates the receiver at the `defer`,
// which is the value Kotlin reads at the end, as nothing can change it in between

class Gate(val name: String) {
    var open = false
    var uses = 0

    fun enter() {
        open = true
        uses++
    }

    fun leave() {
        open = false
        println("leave " + name + " after " + uses)
    }
}

// a parameter, in a try that ends the function: the function defers the call itself
fun through(g: Gate, fail: Boolean): Int {
    g.enter()
    try {
        if (fail) throw IllegalStateException("blocked at " + g.name)
        return g.uses
    } finally {
        g.leave()
    }
}

// a val; the struct changes after the defer, and the method sees the change (it has a pointer receiver)
fun local(n: Int): String {
    val g = Gate("local")
    g.enter()
    try {
        g.uses = n * 10
        println("inside " + g.uses)
    } finally {
        g.leave()
    }
    return "done " + g.uses
}

// a method of a Go struct with a pointer receiver
fun locked(): Int {
    val mu = Mutex()
    var n = 0
    mu.lock()
    try {
        n++
    } finally {
        mu.unlock()
    }
    println("relocked " + mu.tryLock())
    mu.unlock()
    return n
}

// a val of each iteration, in a try with a `continue`
fun rounds(): Int {
    var total = 0
    for (i in 1..3) {
        val g = Gate("round " + i)
        g.enter()
        try {
            if (i == 2) continue
            total += i
        } finally {
            g.leave()
        }
    }
    return total
}

// not deferred as it is (the func literal stays): a var, which the try block changes
fun swapped(): String {
    var g = Gate("first")
    g.enter()
    try {
        g = Gate("second")
        g.enter()
    } finally {
        g.leave()
    }
    return g.name
}

// a var whose Go name starts like a temporary's
fun underscored(): String {
    var _tag = Gate("tag-1")
    try {
        _tag = Gate("tag-2")
    } finally {
        _tag.leave()
    }
    return _tag.name
}

class Holder {
    var gate = Gate("held-1")
}

// a field, which any code may change
fun fieldReceiver(h: Holder) {
    h.gate.enter()
    try {
        h.gate = Gate("held-2")
    } finally {
        h.gate.leave()
    }
}

interface Door {
    fun shut()
}

class Window : Door {
    override fun shut() {
        println("window shut")
    }
}

// an interface: a nil one would panic at the `defer`
fun shutting(d: Door) {
    try {
        println("open")
    } finally {
        d.shut()
    }
}

open class Base {
    fun stop() {
        println("stopped")
    }
}

class Derived : Base()

// an inherited method, which Go promotes through the embedded base
fun stopping() {
    val d = Derived()
    try {
        println("running")
    } finally {
        d.stop()
    }
}

// a method with a value receiver: the defer would copy the struct
fun timed(): Boolean {
    val t = now()
    var seen = false
    try {
        seen = true
    } finally {
        t.isZero()
    }
    return seen
}

fun main() {
    val g = Gate("param")
    println(through(g, false))
    try {
        through(g, true)
    } catch (e: IllegalStateException) {
        println("caught " + e.message)
    }
    println(local(3))
    println(locked())
    println(rounds())
    println(swapped())
    println(underscored())
    fieldReceiver(Holder())
    shutting(Window())
    stopping()
    println(timed())
}
