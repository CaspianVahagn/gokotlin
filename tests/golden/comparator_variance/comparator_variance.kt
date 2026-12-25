// P-530: `Comparator<in T>`, `compareBy(comparator) { }`, `maxOf(a, b, comparator)`, a smart cast given to `compare`.
open class Animal(val name: String, val legs: Int)

class Dog(name: String, val tricks: Int) : Animal(name, 4) {
    override fun toString() = "$name:$tricks"
}

interface Named {
    val name: String
}

class Cat(override val name: String) : Named {
    override fun toString() = name
}

data class P(val n: String, val age: Int)

var built = 0

fun byAnimal(): Comparator<Animal> {
    built++
    println("built $built")
    return compareBy { it.name }
}

object ByTag : Comparator<Animal> {
    override fun compare(a: Animal, b: Animal) = a.name.compareTo(b.name)
}

class Longer<T : Animal>(val c: Comparator<in T>) {
    fun top(xs: List<T>): T = xs.maxWith(c)
}

var other: Comparator<Animal> = ByTag

val byName = Comparator<Named> { a, b -> a.name.compareTo(b.name) }

fun <T : Comparable<T>> mx(xs: List<T>, c: Comparator<in T>): T = xs.maxWith(c)

inline fun <T : Any> inf(c: Comparator<T>): Comparator<T?> = Comparator { a, b -> if (a == null) -1 else if (b == null) 1 else c.compare(a, b) }

interface Sink<T> {
    fun put(t: T): String
}

class Say<T> : Sink<T> {
    override fun put(t: T) = "got $t"
}

inline fun <T : Any> feed(s: Sink<T>, t: T?): String = if (t == null) "none" else s.put(t)

fun main() {
    val dogs = listOf(Dog("b", 1), Dog("a", 2), Dog("c", 0))
    val first: List<Dog> = dogs.sortedWith(byAnimal())
    println(first)
    println(dogs.maxWith(byAnimal()).tricks)
    println(dogs.minWithOrNull(byAnimal())?.tricks)
    println(dogs.maxOfWith(byAnimal()) { it })
    val cats = listOf(Cat("y"), Cat("x"))
    println(cats.sortedWith(byName))
    println(cats.maxWith(byName))
    val m = dogs.toMutableList()
    m.sortWith(byAnimal())
    println(m)
    val s = setOf(Cat("n"), Cat("m"))
    println(s.sortedWith(byName))
    println(dogs.asSequence().sortedWith(byAnimal()).toList())
    val anyOrder = Comparator<Any> { a, b -> a.toString().compareTo(b.toString()) }
    println(listOf(3, 1, 2).sortedWith(anyOrder))
    val chained: Comparator<Dog> = compareBy<Dog> { it.tricks / 10 }.then(byAnimal())
    println(dogs.sortedWith(chained))
    val down = compareBy<Dog> { 0 }.thenDescending(byAnimal())
    println(dogs.sortedWith(down))

    val ps = listOf(P("b", 2), P("A", 1), P("a", 3))
    println(ps.sortedWith(compareBy<P, String>(String.CASE_INSENSITIVE_ORDER) { it.n }))
    println(ps.sortedWith(compareByDescending<P, String>(String.CASE_INSENSITIVE_ORDER) { it.n }))
    println(ps.sortedWith(compareBy<P, Int>(reverseOrder()) { it.age }))
    println(ps.sortedWith(compareBy<P> { 0 }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.n }))
    println(ps.sortedWith(compareBy<P> { 0 }.thenByDescending(naturalOrder<Int>()) { it.age }))
    println(maxOf("a", "b", naturalOrder()))
    println(minOf("a", "b", naturalOrder()))
    println(maxOf("a", "B", "c", String.CASE_INSENSITIVE_ORDER))
    println(minOf("a", "B", "c", String.CASE_INSENSITIVE_ORDER))
    println(maxOf(Cat("q"), Cat("r"), byName))
    println(maxOf(1, 2, reverseOrder()))
    println(mx(listOf(1, 3, 2), reverseOrder()))

    println(listOf("b", null, "a").sortedWith(inf(naturalOrder<String>())))
    println(listOf(2, null, 1).sortedWith(inf(naturalOrder<Int>())))
    println(listOf("b", null, "a").sortedWith(nullsFirst(String.CASE_INSENSITIVE_ORDER)))
    println(dogs.sortedWith(ByTag))
    println(dogs.maxOfWith(ByTag) { it })
    println(dogs.sortedWith(other))
    println(Longer<Dog>(ByTag).top(dogs))
    val narrow: Comparator<in Dog> = ByTag
    println(narrow.compare(dogs[0], dogs[1]) > 0)
    println(maxOf(dogs[0], dogs[1], ByTag))
    println(dogs.sortedWith(compareBy<Dog> { 1 }.then(ByTag)))
    println(feed(Say<String>(), "x"))
    println(feed(Say<Int>(), 3))
    println(feed(Say<Int>(), null))
}
