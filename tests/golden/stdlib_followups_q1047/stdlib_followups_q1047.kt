// P-422 (Q1047, Q1048, Q1049): `String::length` as a property reference, `kotlin.jvm` names without an import, `CharSequence.toString()`

class Person(val name: String, var age: Int)
val Person.shout: String get() = name + "!"

object Util {
    @JvmStatic
    fun twice(n: Int): Int = n * 2

    @JvmField
    val label: String = "util"
}

@JvmName("greeting")
fun greet(name: String): String = "hi " + name

@JvmOverloads
fun pad(s: String, width: Int = 4): String = s + ".".repeat(width - s.length)

fun main() {
    println(listOf("ab", "c").map(String::length))
    val ps = listOf(Person("ann", 3), Person("bo", 4))
    println(ps.map(Person::name))
    println(ps.map(Person::age).sum())
    println(ps.map(Person::shout))
    val f: (String) -> Int = String::length
    println(f("abc"))
    println(Util.twice(4))
    println(Util.label)
    println(greet("x"))
    println(pad("ab"))
    println("hello".replaceFirstChar { c -> c.uppercase() })

}
