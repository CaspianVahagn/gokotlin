// P-857: a converted operand is walked once for each walk, and only as far as it is read; a `var` and a list are read as in Kotlin
var made = 0
fun src(): Sequence<Int> { made++; return generateSequence(1) { println("  next $it"); it + 1 } }
fun main() {
    val b: Sequence<Any> = sequenceOf("x")
    val s = src() + b
    println("made $made")
    println(s.take(2).toList())
    println(s.first())
    println("made $made")
    val t = b + src()
    println("made $made")
    println(t.take(3).toList())
    val once = sequence { println("start"); yield(1); println("mid"); yield(2) }
    val u = once + "tail"
    println("built")
    for (x in u) { println(x); if (x == 1) break }
    println(u.toList())
    var v = sequenceOf(1)
    val w = v + b
    v = sequenceOf(2)
    println(w.toList())
    println((v + b).toList())
    val ml = mutableListOf(1)
    val live = ml.asSequence() + b
    ml.add(2)
    println(live.toList())
    val ml2 = mutableListOf(1)
    val live2 = b + ml2
    ml2.add(2)
    println(live2.toList())
}
