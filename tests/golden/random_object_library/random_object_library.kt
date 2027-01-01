import kotlin.random.Random
import lib.Dice
import lib.group
import lib.isDefault
import lib.source
import lib.sources

fun main() {
    println(source.nextInt(1))
    println(sources().size)
    println(sources()[0] === Random)
    println(Dice().roll())
    println(Dice(source).roll())
    println(isDefault(source))
    println(isDefault(Random(1)))
    val p = source
    println(listOf(p, Random).map { it.nextInt(1) })
    println(group(listOf("a", "bb", "c")) { it.length }.toList().sortedBy { it.first })
}
