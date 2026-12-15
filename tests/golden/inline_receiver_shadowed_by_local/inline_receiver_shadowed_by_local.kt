// P-339 (Q794): an inline function copies its receiver (or argument) into a temporary, which the Go reads as the original value again (`w.Write`,
// not `_t1.Write`). A declaration of the original's name in the inlined body hides that value in Go, so there the temporary stays: every write below
// goes to the outer `Out`, as on the JVM.
class Out(val name: String) {
    fun write(s: String) { println("$name: $s") }
}

inline fun Out.twice(block: Out.() -> Unit) {
    block()
    block()
}

inline fun <T> using(value: T, block: (T) -> Unit) = block(value)

fun viaApply(w: Out) {
    w.apply {
        val w = Out("inner")
        write("apply")
        w.write("apply local")
    }
}

fun viaWith(w: Out) {
    with(w) {
        val w = Out("inner")
        write("with")
        w.write("with local")
    }
}

fun viaRun(w: Out): String = w.run {
    val w = Out("inner")
    write("run")
    name + "/" + w.name
}

fun viaAlso(w: Out) {
    w.also {
        val w = Out("inner")
        it.write("also")
        w.write("also local")
    }
}

fun viaLet(w: Out) {
    w.let {
        val w = Out("inner")
        it.write("let")
        w.write("let local")
    }
}

fun viaUserInline(w: Out) {
    w.twice {
        val w = Out("inner")
        write("twice")
        w.write("twice local")
    }
}

// the receiver is read before and after the local is declared
fun readBeforeAndAfter(w: Out) {
    w.apply {
        write("before")
        val w = Out("inner")
        write("after")
        w.write("local")
    }
}

// the local is in a nested block of the lambda
fun nestedBlock(w: Out, flag: Boolean) {
    w.apply {
        if (flag) {
            val w = Out("inner")
            write("nested block")
            w.write("nested block local")
        }
        write("after block")
    }
}

// a nested inline lambda declares the local
fun nestedInlineLambda(w: Out) {
    w.apply {
        listOf(1, 2).forEach { i ->
            val w = Out("inner$i")
            write("forEach $i")
            w.write("forEach local")
        }
    }
}

// a nested lambda that is a Go closure declares the local
fun nestedClosure(w: Out) {
    w.apply {
        val f = {
            val w = Out("inner")
            write("closure")
            w.write("closure local")
        }
        f()
    }
}

// a shadowing `var`, assigned again
fun shadowingVar(w: Out) {
    w.apply {
        var w = Out("inner")
        write("var 1")
        w = Out("inner2")
        write("var 2")
        w.write("var local")
    }
}

// a parameter of a nested lambda (a Go closure) named like the receiver
fun closureParameter(w: Out) {
    w.apply {
        val g: (Out) -> Unit = { w ->
            write("closure parameter")
            w.write("closure parameter local")
        }
        g(Out("inner"))
    }
}

// a parameter of a nested inline lambda named like the receiver
fun inlineLambdaParameter(w: Out) {
    w.apply {
        using(Out("inner")) { w ->
            write("inline parameter")
            w.write("inline parameter local")
        }
    }
}

// a `val` (not a parameter) is the receiver
fun localReceiver() {
    val w = Out("outer val")
    w.apply {
        val w = Out("inner")
        write("val receiver")
        w.write("val receiver local")
    }
}

// a safe call: the temporary of `?.` is the copy
fun safeCall(w: Out?) {
    w?.let {
        val w = Out("inner")
        it.write("safe let")
        w.write("safe let local")
    }
    w?.apply {
        val w = Out("inner")
        write("safe apply")
        w.write("safe apply local")
    }
}

// the safe call as a value, with an elvis
fun safeCallValue(w: Out?): String = w?.let {
    val w = Out("inner")
    it.name + "/" + w.name
} ?: "none"

// a local in one branch of an `if` does not hide the receiver in the other branch (a Go block each): `w.Write("else")`
fun otherBranch(w: Out, flag: Boolean) {
    w.apply {
        if (flag) {
            val w = Out("inner")
            w.write("then local")
        } else {
            write("else")
        }
    }
}

// a loop variable, a destructured local and a catch parameter named like the receiver
fun otherDeclarations(w: Out) {
    w.apply {
        for (w in listOf(Out("loop"))) {
            write("for")
            w.write("for local")
        }
    }
    w.apply {
        val (w, n) = Pair(Out("pair"), 1)
        write("destructured $n")
        w.write("destructured local")
    }
    w.apply {
        try {
            throw IllegalStateException("boom")
        } catch (w: IllegalStateException) {
            write("catch " + w.message)
        }
    }
}

fun both(a: String, b: String) = println("$a + $b")

// the local is in a block that lowering puts before the call that reads the receiver
fun hoisted(w: Out) {
    w.apply {
        both(name, run {
            val w = Out("hoisted")
            w.name
        })
    }
}

// the same in a Go block of its own, where Go lets the local hide the parameter
fun hoistedNested(w: Out, flag: Boolean) {
    if (flag) {
        w.apply {
            both(name, run {
                val w = Out("hoisted nested")
                w.name
            })
            write("after hoisted")
        }
    }
}

// a local of that name after the last read of the copy hides nothing: `w.Write`
fun declaredAfter(w: Out, flag: Boolean) {
    w.apply { write("first") }
    if (flag) {
        val w = Out("later")
        w.write("later")
    }
}

// no local of that name: the Go reads the parameter itself (`w.Write`), no temporary
fun notHidden(w: Out) {
    w.apply {
        val v = Out("inner")
        write("plain")
        v.write("plain local")
    }
}

fun main() {
    val o = Out("outer")
    viaApply(o)
    viaWith(o)
    println(viaRun(o))
    viaAlso(o)
    viaLet(o)
    viaUserInline(o)
    readBeforeAndAfter(o)
    nestedBlock(o, true)
    nestedInlineLambda(o)
    nestedClosure(o)
    shadowingVar(o)
    closureParameter(o)
    inlineLambdaParameter(o)
    localReceiver()
    safeCall(o)
    safeCall(null)
    println(safeCallValue(o))
    println(safeCallValue(null))
    otherBranch(o, true)
    otherBranch(o, false)
    otherDeclarations(o)
    hoisted(o)
    hoistedNested(o, true)
    declaredAfter(o, true)
    notHidden(o)
}
