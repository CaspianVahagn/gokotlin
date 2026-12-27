// P-780: a local `val` of a range declared as `Iterable<Int>` (or `IntProgression`) is read as `val r = a..b` is
fun end(): Int {
    print("end ")
    return 3
}

fun main() {
    val r: Iterable<Int> = 1..end()
    for (i in r) print(i)
    println()
    println("$r ${r.toString()} ${r == r} ${r != (1..3)}")
    for ((i, v) in r.withIndex()) print("$i:$v ")
    println()
    println("${r.count()} ${r.map { it * 2 }} ${2 in r}")

    val down: Iterable<Int> = 9 downTo 1 step 3
    for (i in down) print(i)
    println(" $down")

    val chars: Iterable<Char> = 'a'..'c'
    for (c in chars) print(c)
    println(" $chars")

    val longs: Iterable<Long> = 1L until 4L
    for (x in longs) print(x)
    println(" $longs")

    val again: Iterable<Int> = r
    val cast = (4..5) as Iterable<Int>
    val progression: IntProgression = 1..3
    for (i in again) print(i)
    for (i in cast) print(i)
    println(" $again $cast $progression ${progression == (1..3 step 1)}")

    val plain = 1..3
    for ((i, v) in plain.withIndex()) print("$i:$v ")
    println()

    val list: Iterable<Any> = (1..3).toList()
    println(list.joinToString())
}
