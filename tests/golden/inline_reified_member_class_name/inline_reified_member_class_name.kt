// P-448 (MQ-007): `T::class.simpleName` in a reified inline member: every call is inlined, the class has no Go function for it.
sealed class Shape
class Circle(val r: Int) : Shape()
object Dot : Shape()

class Checker(val name: String) {
    inline fun <reified T : Shape> expectShape(s: Shape): T = s as? T ?: throw IllegalStateException("$name expected ${T::class.simpleName}")

    inline fun <reified T> kind(): String = T::class.simpleName ?: "?"

    // needs no class of T: a generic Go function next to the class, for Go callers
    inline fun <reified T> isKind(x: Any): Boolean = x is T

    fun own(): String = kind<Circle>() + expectShape<Circle>(Circle(4)).r
}

class Gen<K>(val k: K) {
    inline fun <reified T> kind(): String = "$k " + T::class.simpleName
    inline fun <reified T> both(): String = kind<T>() + ", " + kind<String>()
}

open class Op {
    inline fun <reified T> kind(): String = T::class.simpleName.toString()
}

object Single {
    inline fun <reified T> kind(): String = T::class.simpleName.toString()
}

class WithCompanion {
    companion object {
        inline fun <reified T> kind(): String = T::class.simpleName.toString()
    }
}

enum class Mode {
    ON, OFF;

    inline fun <reified T> kind(): String = name + T::class.simpleName
}

@JvmInline
value class Id(val n: Int) {
    inline fun <reified T> kind(): String = "$n" + T::class.simpleName
}

interface Runs {
    fun run(): String = kind<Circle>()
    private inline fun <reified T> kind(): String = T::class.simpleName.toString()
}

class Runner : Runs

fun main() {
    println(Checker("c").expectShape<Circle>(Circle(1)).r)
    println(runCatching { Checker("c").expectShape<Circle>(Dot) }.exceptionOrNull()?.message)
    println(Checker("c").kind<Int>())
    println(Checker("c").own())
    println(Checker("c").isKind<String>("x"))
    println(Gen(3).kind<Circle>())
    println(Gen("q").both<Circle>())
    println(Op().kind<String>())
    println(Single.kind<Circle>())
    println(WithCompanion.kind<Circle>())
    println(Mode.ON.kind<Dot>())
    println(Id(3).kind<Int>())
    println(Runner().run())
}
