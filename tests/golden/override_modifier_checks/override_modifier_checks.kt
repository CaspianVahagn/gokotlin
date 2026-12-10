// P-155 survey: `final`, access privilege, val-for-var and a changed parameter list are reported like Kotlin does
open class A {
    open fun f() {}
    fun g() {}
    protected open fun h() {}
    open val x: Int = 1
    open var y: Int = 1
}

class B : A() {
    override fun g() {}
    override val x: Long = 1
    override val y: Int = 1
}

class E : A() {
    internal override fun h() {}
}

interface I {
    fun q(a: Int): Int
}

class F : I {
    override fun q(a: Int, b: Int): Int = 1
}

fun main() {}
