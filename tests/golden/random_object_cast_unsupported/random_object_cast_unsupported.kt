import kotlin.random.Random

fun sure(x: Any) = (x as Random.Default).nextInt(1)

fun maybe(x: Any) = (x as? Random.Default)?.nextInt(1)

fun orNull(x: Any?) = x is Random.Default?

// the ways out
fun tested(x: Any) = if (x is Random.Default) x.nextInt(1) else null

fun testedOrNull(x: Any?) = x == null || x is Random.Default

fun main() {
    println(tested(Random))
}
