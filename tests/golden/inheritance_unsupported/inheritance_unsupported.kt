open class Base {
    open fun make(): Base = this
}

class Sub : Base() {
    override fun make(): Sub = this
}

fun main() {
    val s = Sub()
    println(s.make() === s)
}
