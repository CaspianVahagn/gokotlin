// P-337 (MK-28): the default value of an inline function's lambda parameter is inlined like a lambda argument: `{}` is nothing, `{ n = 9 }` its statement.

class Settings {
    var n = 0
}

inline fun settings(configure: Settings.() -> Unit = {}): Settings {
    val s = Settings()
    s.configure()
    return s
}

inline fun preset(configure: Settings.() -> Unit = { n = 9 }): Settings = Settings().apply(configure)

inline fun around(block: () -> Unit = {}) {
    println("before")
    block()
    println("after")
}

// a receiver that is no value to read in place stays a variable, named after its type
inline fun fresh(configure: Settings.() -> Int = { n + 1 }): Int = Settings().configure()

// called twice: the default stays one func literal
inline fun twice(step: Settings.() -> Unit = { n++ }): Settings {
    val s = Settings()
    s.step()
    s.step()
    return s
}

fun main() {
    println(settings().n)
    println(settings { n = 3 }.n)
    println(preset().n)
    println(preset { n = 1 }.n)
    around()
    around { println("inside") }
    println(fresh())
    println(twice().n)
}
