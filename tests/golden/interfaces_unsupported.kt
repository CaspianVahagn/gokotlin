interface A {
    fun hi() = "A"
}

interface B {
    fun hi() = "B"
}

class C : A, B {
    override fun hi() = super<A>.hi() + super<B>.hi()
}

fun interface Check {
    fun ok(x: Int): Boolean
}

fun main() {
    println(C().hi())
    val even = Check { it % 2 == 0 }
    println(even.ok(2))
}
