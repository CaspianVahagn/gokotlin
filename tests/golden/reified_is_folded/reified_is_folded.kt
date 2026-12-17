class Real
class Fake

class Holder(val fake: Fake)

inline fun <reified T> isA(x: Any) = x is T

fun effect(tag: String): Fake {
    println("effect $tag")
    return Fake()
}

fun main() {
    println(isA<Real>(effect("a")))
    println(isA<Fake>(effect("b")))
    val h = Holder(Fake())
    println(isA<Real>(h.fake))
    println(isA<Real>(Fake()))
}
