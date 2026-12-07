// P-116 (Q467): callable references to members of a class of the program

class Counter(var total: Int) {
    fun add(x: Int): Int {
        total += x
        return total
    }

    fun apply(f: (Int) -> Int, v: Int): Int = f(f(v))

    // `::add` inside the class is bound to `this`
    fun twiceAdd(v: Int): Int = apply(::add, v)

    fun twiceAddThis(v: Int): Int = apply(this::add, v)

    fun describe(): String = "total=" + total
}

interface Shape {
    fun area(): Int
}

class Square(val side: Int) : Shape {
    override fun area(): Int = side * side
}

open class Animal(val name: String) {
    open fun sound(): String = "..."
    fun speaker(): () -> String = this::sound
}

class Dog(name: String) : Animal(name) {
    override fun sound(): String = name + " says woof"
}

var made = 0

fun makeCounter(): Counter {
    made++
    return Counter(100)
}

fun main() {
    val c = Counter(0)
    println(c.twiceAdd(1))
    println(c.twiceAddThis(10))

    // bound: the receiver is the object the reference was made on
    val add = c::add
    println(add(5))
    println(c.total)

    // the receiver of a bound reference is evaluated once, when the reference is made
    val bumpNew = makeCounter()::add
    println(bumpNew(1))
    println(bumpNew(1))
    println(made)

    // unbound: the receiver is the first argument
    val unbound = Counter::add
    val other = Counter(1000)
    println(unbound(other, 1))
    println(other.total)
    println(c.total)
    val describe = Counter::describe
    println(describe(other))

    // a reference where a function is expected
    println(listOf(1, 2, 3).map(c::add))

    // an interface member, bound and unbound
    val shape: Shape = Square(3)
    val area = shape::area
    println(area())
    val areaOf = Shape::area
    println(areaOf(Square(4)))

    // a virtual member: the override of the subclass runs
    val dog: Animal = Dog("rex")
    println(dog.speaker()())
    val sound = dog::sound
    println(sound())
    val soundOf = Animal::sound
    println(soundOf(Animal("cat")))
    println(soundOf(dog))
}
