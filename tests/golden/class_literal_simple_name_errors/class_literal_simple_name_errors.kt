// P-302: the instance form needs the static type to be the dynamic one
open class Animal
class Dog : Animal()
interface Shape

fun open(a: Animal): String = a::class.simpleName
fun iface(s: Shape): String = s::class.simpleName
fun any(x: Any): String = x::class.simpleName
fun call(): String = Dog()::class.simpleName
