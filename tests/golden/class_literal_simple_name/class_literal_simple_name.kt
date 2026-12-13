// P-302 (D19): `C::class.simpleName`, `x::class.simpleName` and `T::class.simpleName` are Go string constants
import go.image.Point

class Product(val name: String)
data class Pair2(val a: Int, val b: Int)
object Registry
enum class Color { RED, GREEN }
interface Shape

class Outer {
    class Inner
}

inline fun <reified T : Any> nameOf(): String = T::class.simpleName

fun main() {
    println(Product::class.simpleName)
    println(Pair2::class.simpleName)
    println(Registry::class.simpleName)
    println(Color::class.simpleName)
    println(Shape::class.simpleName)
    println(Outer.Inner::class.simpleName)
    println(Point::class.simpleName)
    println(Int::class.simpleName)
    println(String::class.simpleName)

    val p = Product("a")
    println(p::class.simpleName)
    val d = Pair2(1, 2)
    println(d::class.simpleName)
    println(Registry::class.simpleName)
    val pt = Point()
    println(pt::class.simpleName)
    val label: String? = Product::class.simpleName
    println(label)

    println(nameOf<Product>())
    println(nameOf<Point>())
    println(nameOf<Int>())
}
