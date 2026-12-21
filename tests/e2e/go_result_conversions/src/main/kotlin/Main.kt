import go.example.com.conv.*

fun main() {
    val stats: Map<String, Stat> = stats()
    for (k in stats.keys.sorted()) println("$k ${stats[k]!!.reads} ${stats[k]!!.name}")
    println(noStats().size)
    val back = mapOf("a" to Stat().also { it.name = "xy"; it.reads = 5u }, "b" to Stat().also { it.name = "z"; it.reads = 6u })
    println(total(back))

    val uids: List<UInt> = uids()
    println(uids)
    println(noUids().size)
    println(sum(listOf(1u, 2u, 3u)))
    val mine = listOf(1u, 2u)
    println(echo(mine))
    println(mine)
    println(codes())

    val s = newSignal(3)!!
    println(s.get())
    s.set(4)
    println(read(s))
}
