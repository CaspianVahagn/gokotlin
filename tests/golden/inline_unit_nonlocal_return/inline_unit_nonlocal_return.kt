import gokotlin.fs.forEachLine
import gokotlin.fs.readText
import gokotlin.fs.withTempDir
import gokotlin.fs.writeAtomic
import gokotlin.fs.writeText

// P-294 (Q698): an inline try/finally helper whose block is `Unit` (the last statement is `if (c) return ..`) called as a statement; `val result = block()`
// is a local of type `Unit`, which is no Go variable. The finally runs on the non-local return and on the normal exit.

fun begin(name: String) {
    println("begin $name")
}

fun end(name: String) {
    println("end $name")
}

fun commit(name: String) {
    println("commit $name")
}

fun work(s: String) {
    println("work $s")
}

// the shape of `db.transaction { }`: the block's value is kept in a local until the commit
inline fun <R> tx(name: String, block: () -> R): R {
    begin(name)
    return try {
        val result = block()
        commit(name)
        result
    } finally {
        end(name)
    }
}

// the shape of `forEachLine`: a Unit helper that calls its block in a loop
inline fun forEachItem(items: List<String>, action: (String) -> Unit) {
    begin("items")
    try {
        for (item in items) action(item)
    } finally {
        end("items")
    }
}

// the call in the middle of a function: the non-local return leaves the function, the normal exit goes on after the call
fun middle(c: Boolean): String {
    tx("middle") {
        work("middle")
        if (c) return "returned"
    }
    return "finished"
}

// the call at the end of a Unit function (P-248 tail shape: the finally is a defer of the function)
fun tail(c: Boolean) {
    println("tail $c")
    tx("tail") {
        work("tail")
        if (c) return
        work("after")
    }
}

// Q692: the expression body of a Unit call ends the function as well
fun expressionBody() = tx("expr") { work("expr") }

// a Unit block as a value: `Unit`
fun asValue(): Any = tx("value") { work("value") }

// nested: the non-local return runs the inner finally, then the outer one
fun nested(c: Boolean): Int {
    tx("outer") {
        tx("inner") {
            if (c) return 1
        }
        work("between")
    }
    return 2
}

fun firstLong(items: List<String>): String {
    forEachItem(items) {
        if (it.length > 3) return it
    }
    return "none"
}

fun firstLine(path: String, prefix: String): String {
    forEachLine(path) {
        if (it.startsWith(prefix)) return it
    }
    return "none"
}

fun store(path: String, text: String, stop: Boolean): String {
    writeAtomic(path) {
        writeString(text)
        if (stop) return "stopped"
    }
    return "stored"
}

fun main() {
    println(middle(true))
    println(middle(false))
    tail(true)
    tail(false)
    expressionBody()
    println(asValue())
    println(nested(true))
    println(nested(false))
    println(firstLong(listOf("a", "bb", "cccc", "ddddd")))
    println(firstLong(listOf("a")))
    withTempDir { dir ->
        writeText("$dir/a.txt", "alpha\nbeta\ngamma\n")
        println(firstLine("$dir/a.txt", "b"))
        println(firstLine("$dir/a.txt", "x"))
        println(store("$dir/s.txt", "kept", false))
        println(store("$dir/s.txt", "lost", true))
        println(readText("$dir/s.txt"))
    }
}
