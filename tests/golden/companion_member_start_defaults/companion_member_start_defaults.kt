// P-887: a companion function called without an argument whose default has an effect. The arguments that are given move into temporaries in front of the default; the companion is no value that a
// temporary could hold: the class starts there, and the call names the companion.
fun log(s: String): Int {
    println("arg $s")
    return s.length
}

class Fn {
    companion object {
        init {
            println("START Fn")
        }

        fun g(n: Int, m: Int = log("default")) = n * 10 + m
    }
}

class Own(val n: Int) {
    companion object {
        init {
            println("START Own")
        }
    }
}

class Arg {
    companion object {
        init {
            println("START Arg")
        }

        fun g(own: Own, m: Int = log("default of Arg")) = own.n * 10 + m
    }
}

class Try {
    companion object {
        init {
            println("START Try")
        }

        fun g(n: Int, m: Int = log("default of Try")) = n * 10 + m
    }
}

class If {
    companion object {
        init {
            println("START If")
        }

        fun g(n: Int, m: Int = log("default of If")) = n * 10 + m
    }
}

class Elvis {
    companion object {
        init {
            println("START Elvis")
        }

        fun g(n: Int, m: Int = log("default of Elvis")) = n * 10 + m
    }
}

class Lambda {
    companion object {
        init {
            println("START Lambda")
        }

        fun g(n: Int, m: Int = log("default of Lambda")) = n * 10 + m
    }
}

// the second default reads the first, which then is a temporary too
class Two {
    companion object {
        init {
            println("START Two")
        }

        fun g(a: Int, b: Int = log("b") + a, c: Int = b * 2 + log("cc")) = "$a $b $c"
    }
}

// a default that reads a member of the companion
class Member {
    companion object {
        init {
            println("START Member")
        }

        var base = 5

        fun g(n: Int, m: Int = base + log("default of Member")) = n * 100 + m
    }
}

// a default of an interface, inherited by the companion
interface Shift {
    val by: Int

    fun shifted(n: Int, m: Int = log("default of Shift")) = n + m + by
}

class Inherited {
    companion object : Shift {
        init {
            println("START Inherited")
        }

        override val by = 100
    }
}

class Site {
    companion object {
        init {
            println("START Site")
        }

        fun all(n: Int) {
            println(InSite.g(InSite.g(log("site"), 1)))
            println(g(g(n, 1)))
        }

        private fun g(n: Int, m: Int = log("default in Site")) = n * 10 + m
    }
}

class InSite {
    companion object {
        init {
            println("START InSite")
        }

        fun g(n: Int, m: Int = log("default of InSite")) = n * 10 + m
    }
}

enum class Level {
    LOW, HIGH;

    companion object {
        init {
            println("START Level")
        }

        fun of(n: Int, m: Int = log("default of Level")) = entries[(n + m) % 2]
    }
}

// nothing to start: no statement for the class
class Quiet {
    companion object {
        fun g(n: Int, m: Int = log("default of Quiet")) = n * 10 + m
    }
}

fun elvis(n: Int?): Int {
    return Elvis.g(n ?: return -1)
}

fun yes() = true

fun main() {
    println(Fn.g(Fn.g(log("bb"), 1)))
    println(Arg.g(Own(log("x"))))
    println(Try.g(try { "no".toInt() } catch (e: NumberFormatException) { log("caught") }))
    println(If.g(if (yes()) log("yes") else 2))
    println(elvis(null))
    println(elvis(3))
    println(Lambda.g(log("it").let { it + log("inside") }))
    println(Two.g(log("a").let { it + 1 }))
    println(Two.g(4, c = log("given").let { it + 1 }))
    println(Member.g(if (yes()) log("m") else 2))
    println(Inherited.shifted(log("s").let { it + 1 }))
    Site.all(log("main"))
    println(Own(Level.of(log("lvl")).ordinal).n)
    println(Quiet.g(Quiet.g(log("quiet"), 1)))
}
