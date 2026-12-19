package lib

// P-198b: sealed hierarchy with non-public subclasses, interface members with bodies, open class, enum, data class, object, generic class, type alias

sealed class Shape {
    abstract fun area(): Int
}

class Square(val side: Int) : Shape() {
    override fun area() = side * side
}

internal class Blob : Shape() {
    override fun area() = 0
}

private object Empty : Shape() {
    override fun area() = 0
}

interface Named {
    val name: String
    val title: String get() = "Mx " + name
    fun describe(): String {
        return "named $name"
    }
    fun short() = name.take(3)
}

open class Animal(val legs: Int = 4) : Named {
    override val name: String get() = "animal"
    open fun sound() = "..."
}

enum class Color(val rgb: Int) {
    RED(0xff0000),
    GREEN(0x00ff00) {
        override fun warm() = false
    };

    open fun warm() = true
}

data class Point(val x: Int, val y: Int)

object Registry {
    private val items = mutableListOf<String>()
    fun add(s: String) {
        items += s
    }
    val size get() = items.size
}

class Box<T>(val item: T) {
    fun <R> map(f: (T) -> R): Box<R> = Box(f(item))

    companion object {
        fun <T> of(x: T) = Box(x)
        const val KIND = "box"
    }
}

fun String.exclaim() = "$this!"

typealias Handler = (String) -> String

fun handler(): Handler = { it + "?" }

// the inferred type keeps the alias
fun handlerOf() = handler()
