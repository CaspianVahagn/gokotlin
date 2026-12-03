open class Animal
class Dog : Animal()
class Plain

object Counter {
    var n = 0
}

class Box {
    class Item
}

fun className(x: Any): String = x.toString().let { it.substring(0, it.indexOf("@")) }

fun main() {
    println(className(Animal()))
    println(className(Dog()))
    println(className(Plain()))
    println(className(Counter))
    println(className(Box.Item()).endsWith("Item"))
    println("${Animal()}".startsWith("Animal@"))
    val a: Animal = Animal()
    println(a.toString().startsWith("Animal@"))
}
