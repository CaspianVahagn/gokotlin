// P-248: an inlined `use { }` (and other inline functions around a `try`) that ends a function is deferred by the function itself; a `try` at the end of
// a tail `try` or of a `try` closure is deferred after the outer handlers. The close and the suppressed exception are exactly those of Kotlin's `use`.

class Res(val name: String, val failOnClose: Boolean = false) : Closeable {
    override fun close() {
        println("close " + name)
        if (failOnClose) throw IllegalStateException("close failed: " + name)
    }
}

class Boom(m: String) : Exception(m)

// expression body: the value of the block is the result
fun length(r: Res): Int = r.use { it.name.length }

// `val n = use { }; return n`: the copy is the value itself
fun copied(): Int {
    val n = Res("copied").use { r ->
        println("in " + r.name)
        r.name.length * 2
    }
    return n
}

// a function without a result
fun unitUse(name: String) {
    Res(name).use { println("unit " + it.name) }
}

// a non-local return from the block and a `return@use` in the middle of it
fun early(stop: Int): Int {
    val n = Res("early" + stop).use { r ->
        if (stop == 1) return 100
        if (stop == 2) return@use 200
        println("not stopped " + r.name)
        300
    }
    return n
}

// two resources: the inner one is closed first, both by the function's defers
fun nested(failInner: Boolean): String = Res("outer").use { a ->
    Res("inner", failOnClose = failInner).use { b ->
        a.name + "+" + b.name
    }
}

// the body throws and the close throws too: the body's exception goes on to the caller with the close failure suppressed
fun bothFail() {
    Res("both", failOnClose = true).use { throw Boom("body") }
}

// a `use` at the end of a tail `try`: the handler of the outer `try` runs after the close
fun guarded(fail: Boolean): String {
    try {
        println("guarded " + fail)
        return Res("guarded").use { r ->
            if (fail) throw Boom("from " + r.name)
            "ok " + r.name
        }
    } catch (e: Boom) {
        return "caught " + e.message
    }
}

// a `use` at the end of a `try` that does not end the function: deferred by the `try`'s closure
fun inClosure(fail: Boolean): String {
    var text = "none"
    try {
        Res("closure").use { r ->
            if (fail) throw Boom("closure " + r.name)
            text = "used " + r.name
        }
    } catch (e: Boom) {
        text = "caught " + e.message + " suppressed " + e.suppressed.size
    }
    println("after the try: " + text)
    return text
}

// a second `use` in the function declares its own `primary`: the tail one keeps a block of its own
fun twice(): Int {
    Res("first").use { println("first " + it.name) }
    return Res("second").use { it.name.length }
}

// runCatching that ends a function: the failure is the named result
fun parse(s: String): Result<Int> = runCatching {
    if (s.isEmpty()) throw Boom("empty")
    s.length
}

// a lambda that ends with `use`
fun viaLambda(r: Res): Int {
    val lengthOf: (Res) -> Int = { x -> x.use { it.name.length + 1 } }
    return lengthOf(r)
}

// an inline function with an early `return` that ends in a `try` (inside `run`): the `break` after the `try` stays, as the `try` can complete now
inline fun pickTry(a: Boolean, c: Boolean): Int {
    if (a) return 1
    run {
        try {
            if (c) throw Boom("c")
            return 2
        } catch (e: Boom) {
            return 3
        }
    }
}

fun picked(a: Boolean, c: Boolean): Int = pickTry(a, c)

// not at the end (the closure stays): the value of `use` is read after it
fun readAfter(): Int {
    val n = Res("after").use { 4 }
    println("read " + n)
    return n
}

// not at the end (the closure stays): a statement follows `use`
fun followed() {
    Res("followed").use { println("body followed") }
    println("then followed")
}

fun main() {
    println("length " + length(Res("abc")))
    println("copied " + copied())
    unitUse("u")
    println("early " + early(1))
    println("early " + early(2))
    println("early " + early(3))
    println("nested " + nested(false))
    try {
        nested(true)
    } catch (e: IllegalStateException) {
        println("nested caught " + e.message)
    }
    try {
        bothFail()
    } catch (e: Boom) {
        println("both caught " + e.message + " suppressed " + e.suppressed.size + " " + e.suppressed[0].message)
    }
    println(guarded(false))
    println(guarded(true))
    inClosure(false)
    inClosure(true)
    println("twice " + twice())
    println("parse " + parse("abcd").getOrNull() + " " + parse("").exceptionOrNull()?.message)
    println("lambda " + viaLambda(Res("lam")))
    println("picked " + picked(false, true) + " " + picked(false, false) + " " + picked(true, false))
    println("readAfter " + readAfter())
    followed()
}
