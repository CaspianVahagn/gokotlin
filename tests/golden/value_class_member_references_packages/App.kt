// P-644: references to members of a value class of another Go package.
import geo.Id
import geo.Vec
import geo.scaled

fun main() {
    val vs = listOf(Vec(1.0, 2.0), Vec(3.0, 4.0))
    println(vs.zip(vs, Vec::dot))
    println(vs.map(vs[1]::dot))
    println(vs.map(Vec::half))
    println(vs.map(Vec::sum))
    val label: () -> String = vs[0]::label
    val sum = vs[0]::sum
    println(label() + sum())
    println(listOf(1, 2).map(Id(4)::plus))
    println(vs.zip(listOf(2.0, 3.0), Vec::scaled))
}
