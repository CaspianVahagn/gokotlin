// P-813: Kotlin evaluates the source of a loop before the loop variable exists, so both may have one name. Go's `for x := 1; x <= x; x++` never ends: there the loop variable is `x_1`.
fun upTo(x: Int) { for (x in 1..x) println("upTo $x"); println(x) }
fun until(x: Int) { for (x in 0 until x) println("until $x") }
fun downTo(x: Int) { for (x in 3 downTo x) println("downTo $x") }
fun step(x: Long) { for (x in 1L..x step 2) println("step $x") }
fun chars(x: Char) { for (x in 'a'..x) println("chars $x") }
fun fromIt(x: Int) { for (x in x..x + 1) println("fromIt $x") }
fun toLimit(x: Long) { for (x in Long.MAX_VALUE - x..Long.MAX_VALUE) println("toLimit $x") }
fun each(x: Int) { (1..x).forEach { x -> println("each $x") }; repeat(x) { x -> println("repeat $x") } }
fun chained(x: Int) { println((1..x).map { x -> x * 2 }); println((1..x).filter { x -> x > 1 }.sumOf { x -> x }) }
fun built(x: Int) { println(List(x) { x -> x }); println(IntArray(x) { x -> x * x }.toList()); println(buildList { for (x in 1..x) add(x) }) }
fun nested(x: Int, y: Int) { for (x in 1..x) for (y in x..y) println("nested $x $y"); for (x in 1..x) for (x in 1..x) println("twice $x") }
fun captured(x: Int) { val fs = ArrayList<() -> Int>(); for (x in 1..x) fs += { x }; println(fs.map { it() }) }
fun ofLocal() {
    fun x() = 2
    for (x in 1..x()) println("ofLocal $x")
}
fun inBody(b: Int) { for (i in 1..b) { val b = i * 10; println("inBody $b") }; println(b) } // the end is read in the header, where the `b` of the body is not visible

fun lists(x: List<Int>) { for (x in x) println("list $x"); for (x in x.indices) println("index $x"); for ((x, y) in x.withIndex()) println("both $x $y") }
fun sets(i: Set<Int>) { for ((i, x) in i.withIndex()) println("set $i $x"); i.withIndex().forEach { (i, x) -> println("forEach $i $x") } }
fun ranges(x: Int) { for ((i, x) in (1..x).withIndex()) println("range $i $x"); (1..x).withIndex().forEach { (i, x) -> println("forEach $i $x") } }
fun texts(s: String) { for (s in s) println("text $s"); for ((s, c) in s.withIndex()) println("text $s $c") }
fun sequences(s: Sequence<Int>) { for (s in s) println("seq $s"); for ((s, t) in s.withIndex()) println("seq $s $t") }
fun iterables(it: Iterable<Int>) { for (it in it) println("iterable $it"); it.withIndex().forEach { (it, x) -> println("iterable $it $x") } }
fun maps(m: Map<String, Int>) { for (m in m.keys) println("key $m"); for (m in m.values) println("value $m"); for ((m, n) in m) println("$m $n") }

// the live value of an entry is read from the map in the body
fun live(k: MutableMap<String, Int>) {
    val o = k
    k.entries.forEach { (k, v) -> o[k] = v + 1; println("live $k $v ${o[k]}") }
    for ((k, v) in k) { o[k] = v + 1; println("live $k $v ${o[k]}") }
}

private fun i(): Set<Int> = setOf(3)

class IP(val i: Set<Int>) {
    fun show() { for ((i, x) in i.withIndex()) println("member $i $x"); for (i in 1..i.size) println("member $i") }
}

fun main() {
    upTo(3); until(2); downTo(2); step(3); chars('b'); fromIt(5); toLimit(1); each(2); chained(3); built(2); nested(2, 2); captured(2); ofLocal(); inBody(2)
    lists(listOf(7, 8)); sets(setOf(4)); ranges(2); texts("ab"); sequences(sequenceOf(5)); iterables(listOf(6)); maps(mapOf("m" to 2))
    live(mutableMapOf("z" to 1))
    val i = setOf(4)
    for ((i, x) in i.withIndex()) println("local $i $x")
    println(i()); IP(setOf(9)).show()
}
