@file:JvmName("Names")
// P-514: the annotations of `kotlin.jvm` have no effect: a warning at each use, in every form
import kotlin.jvm.JvmInline as Boxless

@Boxless value class A(val v: Int)
@kotlin.jvm.JvmInline value class B(val v: Int)

object Util {
    @JvmStatic fun twice(n: Int) = n * 2
    @JvmField val label = "util"
    @get:JvmStatic val size get() = 3
}

class C(@JvmField val x: Int, @get:JvmName("why") @set:JvmName("setWhy") var y: Int) {
    @JvmOverloads constructor(x: Int) : this(x, 7)

    @JvmName("add")
    @JvmOverloads
    fun plus(a: Int = 1, b: Int = 2) = x + y + a + b

    val z: Int @JvmName("zed") get() = x * y
}

@Suppress("JVM_ANNOTATION_WITHOUT_EFFECT")
class Quiet {
    @JvmField val x = 1
    @JvmName("f1") fun f() = x
}

@Suppress("JVM_ANNOTATION_WITHOUT_EFFECT") @Boxless value class Q(val v: Int)

/** An annotation of the program with the name of one of them. */
class Own {
    annotation class JvmName(val name: String)

    @JvmName("x") fun f() = 5
}

fun main() {
    println("${A(1).v} ${B(2).v} ${Util.twice(4)} ${Util.label} ${Util.size}")
    val c = C(1)
    c.y = 5
    println("${c.x} ${c.y} ${c.plus()} ${c.plus(b = 0)} ${c.z}")
    println("${Quiet().f()} ${Q(4).v} ${Own().f()}")
}
