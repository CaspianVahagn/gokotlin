package lib

// P-886: an enum and a value class of another Go package, or of a library: the program starts them where it uses them
fun log(s: String): Int {
    println(s)
    return s.length
}

enum class Level {
    LOW, HIGH;

    fun next() = entries[(ordinal + 1) % 2]

    private companion object {
        val t = log("lib Level")
    }
}

enum class Mode {
    FAST, SLOW;

    companion object {
        init {
            println("lib Mode")
        }

        fun of(n: Int) = entries[n % 2]
    }
}

enum class ByName { A, B; companion object { init { println("lib ByName") } } }

// its start cannot be told: the program starts nothing
enum class Code(val code: Int) {
    X(1), Y(2);

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun of(code: Int) = byCode[code]
    }
}

@JvmInline
value class Id(val n: Int) {
    companion object {
        init {
            println("lib Id")
        }
    }
}

@JvmInline
value class Key(val s: String) {
    private companion object {
        val t = log("lib Key")
    }
}

fun level(l: Level = Level.HIGH) = l.ordinal

inline fun measure(f: (Mode) -> Int): Int {
    println("measure")
    return f(Mode.SLOW)
}
