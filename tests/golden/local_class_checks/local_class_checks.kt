// P-819: the checks of a class inside a function body: a missing member, a `final` member, a member without `override`, result types, access, `overrides nothing`
interface Shape {
    fun area(): Int
    val name: String
}

abstract class Base {
    abstract fun size(): Int
    open fun kind(): String = "base"
    fun id(): Int = 1
}

open class Account {
    open var limit: Int = 100
    fun owner(): String = "owner"
}

fun missing() {
    val s = object : Shape { }
    println(s.area())
}

fun missingInClass(): Int {
    class Half : Base() {
        override fun kind(): String = "half"
    }
    return Half().size()
}

// a call through `Account` ran this one
fun finalMember(): Account = object : Account() {
    override fun owner(): String = "somebody else"
}

fun hidden(): Base {
    class Square : Base() {
        override fun size(): Int = 4
        fun kind(): String = "square"
        fun id(): Int = 2
    }
    return Square()
}

fun widerTypes(): Shape = object : Shape {
    override fun area(): Int? = null
    override val name: Any = 1
}

fun lessAccess(): Account = object : Account() {
    internal override var limit: Int = 1
    override fun close() {}
}

fun main() {
    missing()
    println(finalMember().owner())
    println(hidden().kind())
}
