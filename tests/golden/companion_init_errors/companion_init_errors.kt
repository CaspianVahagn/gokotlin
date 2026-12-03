fun make(label: String): String {
    println("make " + label)
    return label
}

fun risky(): Int {
    println("risky")
    throw IllegalStateException("boom")
}

class Config(val name: String) {
    companion object {
        var count = 0
        val tag: String
        val seen: Int

        init {
            println("config init")
            count = 5
            tag = make("tag")
            val twice = count * 2
            seen = twice
        }

        val label = make("label")

        init {
            println("second init " + count)
            count += 1
        }

        fun describe() = tag + ":" + count + ":" + seen
    }
}

class Broken {
    companion object {
        val value = risky()
        fun get() = value
    }
}

class Guarded {
    companion object {
        init {
            println("guarded init")
            throw IllegalArgumentException("bad init")
        }
        fun ping() = "pong"
    }
}

object Cfg {
    val v = risky()
}

fun main() {
    println("start")
    println(Config.describe())
    println(Config.count)
    println(Config("a").name)

    try {
        println(Broken.get())
    } catch (e: ExceptionInInitializerError) {
        println("first: " + e.cause?.message + " " + (e.cause is IllegalStateException) + " " + e.message)
    }
    try {
        println(Broken.get())
    } catch (e: NoClassDefFoundError) {
        println("second: " + e.message)
    }
    try {
        val b = Broken()
        println(b === b)
    } catch (e: Error) {
        println("third: " + (e is NoClassDefFoundError) + " " + (e is LinkageError))
    }

    try {
        println(Guarded.ping())
    } catch (e: Throwable) {
        println("guarded: " + (e is ExceptionInInitializerError).toString() + " " + e.cause?.message)
    }
    try {
        println(Guarded.ping())
    } catch (e: Throwable) {
        println("again: " + e.message)
    }

    try {
        println(Cfg.v)
    } catch (e: ExceptionInInitializerError) {
        println("object: " + e.cause?.message)
    }
    try {
        println(Cfg.v)
    } catch (e: NoClassDefFoundError) {
        println("object again: " + e.message)
    }
}
