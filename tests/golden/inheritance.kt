abstract class Shape(val name: String) {
    abstract fun area(): Double
    open fun describe(): String = name + " area=" + area()
    fun twice(): String = describe() + "/" + describe()
    protected fun tag(): String = "[" + name + "]"
    fun tagged(): String = tag() + describe()
}

class Circle(val r: Double) : Shape("circle") {
    override fun area() = 3.0 * r * r
    override fun describe() = "round " + super.describe()
}

open class Square(val side: Double) : Shape("square") {
    override fun area() = side * side
}

class Cube(side: Double) : Square(side) {
    override fun describe() = "cube " + super.describe()
}

open class A {
    open fun f() = "A"
    fun g() = f()
}

class B : A() {
    override fun f() = "B"
}

open class Base {
    var n = 7
    val early = who()
    init {
        println("Base init sees " + who())
    }
    open fun who() = "base"
}

class Derived : Base() {
    var m = 5
    override fun who() = "derived m=" + m
}

open class Animal(val legs: Int) {
    open val sound: String = "..."
    open val kind: String
        get() = "animal"
    fun intro() = kind + " says " + sound + " on " + legs + " legs"
}

class Dog : Animal(4) {
    override val sound: String = "woof"
    override val kind: String
        get() = "dog"
}

open class Counter(var count: Int) {
    constructor() : this(10)
    open fun bump(): Int {
        count++
        return count
    }
}

class Step(private val by: Int) : Counter() {
    override fun bump(): Int {
        super.bump()
        count += by
        return count
    }
}

interface Named {
    fun label(): String = "named"
}

open class Tagged : Named {
    override fun label() = "tagged " + super<Named>.label()
}

class Fancy : Tagged()

interface Left {
    fun hi() = "L"
}

interface Right {
    fun hi() = "R"
}

class Both : Left, Right {
    override fun hi() = super<Left>.hi() + super<Right>.hi()
}

fun kind(s: Shape): String = if (s is Circle) "circle r=" + s.r else if (s is Square) "square" else "other"

fun cubeAsShape(): Shape = Cube(1.0)

fun main() {
    val shapes: List<Shape> = listOf(Circle(1.0), Square(2.0), Cube(3.0))
    for (s in shapes) {
        println(s.describe())
        println(s.twice())
        println(s.tagged())
        println(kind(s))
    }
    println(B().g())
    val a: A = B()
    println(a.g())
    println(A().g())
    val d = Derived()
    println(d.early)
    println(d.n)
    println(Dog().intro())
    println(Animal(2).intro())
    println(Step(5).bump())
    println(Counter().bump())
    println(Fancy().label())
    println(Both().hi())
    val x: Shape = cubeAsShape()
    println(x is Square)
    println(x is Circle)
    println((x as Square).side)
    val c = x as? Cube
    println(c == null)
    println((shapes[0] as? Cube) == null)
}
