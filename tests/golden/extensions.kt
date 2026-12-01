class Circle(val r: Double) {
    fun area(): Double = 3.0 * r * r
}

class Box(var v: Int)

class Greeter(val prefix: String) {
    fun Int.greet(): String = prefix + " " + this

    fun hi(): String = 4.greet()
}

interface Named {
    fun label(): String
}

class Cat(val name: String) : Named {
    override fun label(): String = "cat " + name
}

fun String.shout(): String = uppercase() + "!"

fun Int.twice(): Int = this * 2

fun Circle.describe(): String = "circle r=" + r + " area=" + area()

fun String.describe(): String = "string " + this

fun Int.describe(): String = "int " + this

fun Named.hello(): String = "hello " + label()

fun String?.orEmpty2(): String = this ?: "empty"

val String.doubled: String
    get() = this + this

var Box.value: Int
    get() = v * 10
    set(x) {
        v = x / 10
    }

fun main() {
    println("abc".shout())
    println(5.twice())
    println(Circle(2.0).describe())
    println(Cat("tom").hello())
    println("x".describe())
    println(7.describe())
    val n: String? = null
    println(n.orEmpty2())
    println("kt".orEmpty2())
    println("kt".doubled)
    val b = Box(3)
    println(b.value)
    b.value = 50
    println(b.v)
    println(Greeter("hey").hi())
}
