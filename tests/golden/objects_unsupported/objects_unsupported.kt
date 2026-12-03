open class Base

class P {
    companion object : Base()
}

fun P.Companion.ext(): Int = 2

class Q {
    companion object {
        class Inner
    }
}

fun main() {
}
