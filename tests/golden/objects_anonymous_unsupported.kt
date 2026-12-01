interface Named {
    fun label(): String
}

open class Shape(val name: String) {
    fun named(): Named = object : Named {
        override fun label() = name
    }
}

fun main() {
    println(Shape("circle").named().label())
}
