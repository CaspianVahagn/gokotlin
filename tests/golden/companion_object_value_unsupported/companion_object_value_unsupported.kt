interface Shape {
    fun sides(): Int
}

class Square {
    companion object : Shape {
        override fun sides() = 4
    }
}

class Plain {
    companion object {
        fun f() = 1
    }
}

fun main() {
    val a = Square
    val b = Plain
    println(listOf(Plain).size)
    println(listOf(Square).size)
    val c = Int
    // the ways out
    val d: Shape = Square
    println(d.sides() + Plain.f() + listOf<Shape>(Square).size)
}
