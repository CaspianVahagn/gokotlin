open class Base {
    open fun make(): Base = this
}

class Sub : Base() {
    override fun make(): Sub = this
}

object Single : Base()

data class Closed(val n: Int)

fun main() {
    val s = Sub()
    println(s.make() === s)
}
