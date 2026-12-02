interface Named {
    fun label(): String
}

open class Box<T>(val value: T) {
    fun named(): Named = object : Named {
        override fun label() = "box " + value
    }
}

fun main() {
    println(Box(3).named().label())
}
