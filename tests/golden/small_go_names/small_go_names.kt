// P-645 (GG-007..011, GG-018): constant indices, the receiver's name, names without letters, a Greek constant, `math.Pi`, `flatMap` inside `mapOf`
import kotlin.math.PI

value class Vec(val x: Double, val y: Double) {
    infix fun dot(v: Vec) = x * v.x + y * v.y
    infix fun `×`(o: Vec) = x * o.y - y * o.x
    infix fun `·`(o: Vec) = x * o.x + y * o.y
}

class Tree(val t: Int) {
    fun add(t: Int) = this.t + t
}

const val π = 3.0
const val LIMIT = 3.0
const val I = 1

fun f(x: Double) = x * π + LIMIT
fun turn(t: Double) = 2.0 * PI * t

class Grid {
    val cells = DoubleArray(6)
    operator fun get(i: Int, j: Int) = cells[2 * i + j]
    operator fun set(i: Int, j: Int, v: Double) {
        cells[2 * i + j] = v
    }
}

fun twice(n: Int) = listOf(n, n)

val table: Map<String, List<Int>> = mapOf("x" to listOf(1, 2).flatMap { twice(it) })

fun main() {
    val a = Vec(1.0, 2.0)
    println(a dot Vec(3.0, 4.0))
    println(a `×` Vec(3.0, 4.0))
    println(a `·` Vec(3.0, 4.0))
    println(Tree(1).add(2))
    println(f(2.0))
    println(turn(1.0))
    val g = Grid()
    g[0, 1] += 5.0
    g[I, 0] += 2.0
    g.cells[0] += 1.0
    g.cells[2]++
    println(g.cells.joinToString())
    var i = 0
    val xs = intArrayOf(1, 2, 3)
    xs[i++] += 10
    xs[++i] += 100
    println("${xs.joinToString()} $i")
    println(table)
    val own = mutableListOf(1, 2)
    val pair = "k" to own
    println(pair)
}
