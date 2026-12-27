package lib

// P-726: the classes that a program extends and whose `super.toString()` it calls
open class Failed(m: String) : Exception(m)

open class Told : Failed("told") {
    override fun toString() = "Told<" + super.toString() + ">"
}

open class Plain(val n: Int)

open class Printed(val n: Int) {
    override fun toString() = "Printed($n) " + super.toString().substringBefore("@")
}
