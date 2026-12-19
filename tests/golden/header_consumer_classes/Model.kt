package model

// P-198c: class-model cases of a library that a program uses through its header

// an open generic class that the program extends with a type argument
open class Repo<T> {
    private val items = mutableListOf<T>()

    open fun add(x: T) {
        items.add(x)
    }

    fun count(): Int = items.size
    open val title: String get() = "repo"
}

// an exception class that the program throws, catches and extends
open class AppError(message: String) : Exception(message)
class NotFound(val key: String) : AppError("not found: $key")

// a data object in a sealed class
sealed class Result {
    data class Ok(val value: Int) : Result()
    data object Missing : Result()
}

// a nested class, an enum with valueOf
class Outer(val n: Int) {
    class Inner(val m: Int) {
        fun sum(o: Outer) = o.n + m
    }
}

enum class Level { LOW, HIGH }

// Comparable and toString / equals of its own
class Version(val major: Int, val minor: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int = if (major != other.major) major - other.major else minor - other.minor
    override fun toString() = "$major.$minor"
    override fun equals(other: Any?) = other is Version && other.major == major && other.minor == minor
    override fun hashCode() = major * 31 + minor
}

// a top-level var and a property with a custom setter
var counter = 0
var named: String = "x"
    set(value) {
        field = value.trim()
    }

// lateinit, a @Throws member
class Session {
    lateinit var user: String

    @Throws(IllegalStateException::class)
    fun check(): Int = if (user.isEmpty()) throw IllegalStateException("empty") else user.length
}

// an object and a companion that are values of an interface
interface Source {
    fun next(): Int
}

object Zero : Source {
    override fun next() = 0
}

class Gen(val start: Int) {
    companion object : Source {
        override fun next() = 42
    }
}

// a data class that is a field of a program data class used as a map key
data class Coord(val x: Int, val y: Int)

// a function type alias and a bound member reference target
typealias Mapper = (Int) -> Int

class Scaler(val k: Int) {
    fun scale(x: Int) = x * k
}

fun apply(xs: List<Int>, m: Mapper): List<Int> = xs.map(m)

annotation class Marker(val why: String)

// a vararg that the program spreads a Go slice into: the library's function makes a nil one empty itself (P-325)
fun countBytes(vararg bs: Byte): Int = bs.size

// a library function with an effect, called by a companion initialiser of the program: the companion is lazy (its initialiser runs on first use)
fun loud(x: Int): Int {
    println("computed $x")
    return x
}
