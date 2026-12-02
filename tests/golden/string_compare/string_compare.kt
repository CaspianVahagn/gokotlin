// Q205: `"a" < "b"`, String.compareTo, an explicit compareTo of primitives, a Comparable class comparing by a String key.
class Person(val name: String, val age: Int) : Comparable<Person> {
    override fun compareTo(other: Person): Int = name.compareTo(other.name)
    override fun toString(): String = "$name($age)"
}

fun sign(n: Int): Int = if (n < 0) -1 else if (n > 0) 1 else 0

fun main() {
    val zero = 0.0
    val nan = zero / zero
    val a = "apple"
    val b = "banana"
    println(a < b)
    println(a >= b)
    println(b > a)
    println(a <= "apple")
    println("a".compareTo("c"))
    println("ab".compareTo("abcd"))
    println("b".compareTo("a"))
    println(sign(a.compareTo(b)))
    println(sign(b.compareTo(a)))
    println(a.compareTo("apple"))
    println(1.compareTo(2))
    println(5.compareTo(5))
    println(7L.compareTo(3L))
    println('a'.compareTo('b'))
    println(2.5.compareTo(1.5))
    println(nan.compareTo(1.0))
    println(1.0.compareTo(nan))
    println(0.0.compareTo(-0.0))
    println(1.5f.compareTo(2.5f))
    val people = listOf(Person("Zoe", 30), Person("Adam", 41), Person("Mia", 25))
    println(people.sorted())
    println(people.maxOrNull())
    println(Person("A", 1) < Person("B", 2))
}
