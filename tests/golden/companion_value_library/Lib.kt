package lib

// P-654: companions that another Go package uses as a value or as a statement: they start where JVM Kotlin starts them
interface Named {
    val name: String
}

class L {
    companion object : Named {
        init { println("init L") }
        override val name = "l"
        fun hello(): String = "hello"
    }
}

/** Nothing to run: the program reads the variable only. */
class Inert {
    companion object : Named {
        override val name = "inert"
    }
}

/** No value (it implements nothing): only a statement can start it. */
class Plain {
    companion object {
        init { println("init Plain") }
        const val SIZE = 1
    }
}

/** Started by its own package alone: no exported function. */
class Own {
    companion object : Named {
        init { println("init Own") }
        override val name = "own"
    }
}

fun own(): Named = Own

enum class Level {
    LOW;

    companion object : Named {
        override val name = load("level")
    }
}

interface Source {
    companion object : Named {
        override val name = load("source")
    }
}

class Outer {
    class Inner {
        companion object : Named {
            override val name = load("inner")
        }
    }
}

fun load(s: String): String {
    println("load $s")
    return s
}

class Spliced {
    companion object : Named {
        override val name = load("spliced")
    }
}

inline fun spliced(f: (Named) -> Unit) {
    f(Spliced)
    println("spliced")
}

class Broken {
    companion object : Named {
        override val name = load("broken")
        init { check(name == "whole") { "no" } }
    }
}

/** A function of the source has the name that the start of `Taken` would have: it keeps it. */
class Taken {
    companion object : Named {
        override val name = load("taken")
    }
}

fun startTakenCompanion() = println("the function of the user")
