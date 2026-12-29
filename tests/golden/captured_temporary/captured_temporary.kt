// P-830: the element of an inlined loop is a temporary in Go; a local function or lambda that reads it numbers its own temporaries and must not hide it
var g = 5
fun next(): Int { g++; return 70 }
fun <T> run2(f: () -> T): T { f(); return f() }
fun main() {
    var len = 3
    (1..2).forEach { k ->
        fun step(): String { val sum = g + next(); return buildString { println("k=$k $sum"); append(len) } }
        val nil: Int = emptyMap<Int, Int>().values.sum() % 1000
        println(step())
    }
    (1..2).forEach { k ->
        fun step(): String { val item: Int? = emptyList<Int>().singleOrNull(); return buildString { println("k=$k"); append(len); append(9) } }
        val nil: Int = emptyMap<Int, Int>().values.sum() % 1000
        step()
    }
    (1..2).forEach { k ->
        val f = { val a = g + next(); run2 { val b = g + next(); buildString { append("$k $a $b"); append(len) } } }
        val nil: Int = emptyMap<Int, Int>().values.sum()
        println(f())
        len++
    }
    listOf("a" to 1).forEach { (s, n) ->
        fun step(): String { val sum = g + next(); return buildString { println("$s$n $sum"); append(len) } }
        val nil: Int = emptyMap<Int, Int>().values.sum()
        println(step())
    }
}
