// P-815: `E.entries` is a list, so the index is the one of Go's `range`, not a counter
enum class Show { Points, Lines, Faces }

fun main() {
    for ((n, show) in Show.entries.withIndex()) println("$n $show")
    Show.entries.withIndex().forEach { (n, show) -> println("$n ${show.name}") }
    println(Show.entries.withIndex().map { (n, show) -> show.name.length * n })
    val fs = ArrayList<() -> String>()
    for ((n, show) in Show.entries.withIndex()) fs.add { "$n$show" }
    println(fs.map { it() })
    println(Show.entries.withIndex().last { it.value != Show.Faces }.index)
}
