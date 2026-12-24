// P-480: `one(D(1), D<Any>(1))`, whose `T` Kotlin infers as `D<out Any>`; a nullable class value for a nullable bound.
data class D<T>(val a: T)
fun <T> one(a: T, b: T) = a == b
interface Named { fun name(): String }
fun <T : Named?> namedArg(t: T): String = t?.name() ?: "none"
class Dog : Named { override fun name() = "d" }
fun main() {
    println(one(D(1), D<Any>(1)))
    println(one(D(1), D<Any>("a")))
    val d: Dog? = null
    println(namedArg(d) + namedArg(Dog()) + namedArg<Named?>(null))
}
