// return, break and continue out of a finally block cancel the exception in flight (Q134);
// a return inside a try block of a constructor (Q134)

fun swallowed(): Int {
    try {
        throw IllegalStateException("lost")
    } finally {
        return 7
    }
}

fun overrides(): Int {
    try {
        return 1
    } finally {
        return 2
    }
}

// the jump is conditional: without it the exception goes on
fun maybe(skip: Boolean): String {
    try {
        throw IllegalArgumentException("boom")
    } finally {
        if (skip) return "cancelled"
        println("finally ran")
    }
}

fun inLoop(): Int {
    var n = 0
    for (i in 1..5) {
        try {
            if (i == 2) throw RuntimeException("two")
            n += i
        } finally {
            if (i == 2) continue
            if (i == 4) break
            n += 100
        }
    }
    return n
}

fun withCatch(): String {
    try {
        try {
            throw IllegalStateException("inner")
        } catch (e: IllegalStateException) {
            throw RuntimeException("from catch")
        } finally {
            return "finally wins"
        }
    } catch (e: RuntimeException) {
        return "outer caught"
    }
}

// `return` is not allowed in an init block: a secondary constructor has it
class Config {
    var size = 0

    constructor(raw: String) {
        try {
            if (raw.isEmpty()) {
                size = -1
                return
            }
            size = raw.length
        } finally {
            println("constructor done")
        }
        size = size * 10
    }
}

class Early {
    var tag = "start"

    constructor(flag: Boolean) {
        try {
            if (flag) return
            tag = "late"
        } catch (e: Exception) {
            tag = "caught"
        }
        tag = tag + "!"
    }
}

fun main() {
    println(swallowed())
    println(overrides())
    println(maybe(true))
    try {
        println(maybe(false))
    } catch (e: IllegalArgumentException) {
        println("propagated " + e.message)
    }
    println(inLoop())
    println(withCatch())
    println(Config("abc").size)
    println(Config("").size)
    println(Early(true).tag)
    println(Early(false).tag)
}
