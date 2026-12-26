// P-645 (GG-004): a companion whose values only construct objects from constants is eager; one that can be seen to run stays lazy
var order = ""

value class Vec(val x: Double, val y: Double) {
    infix fun dot(o: Vec) = x * o.x + y * o.y

    companion object {
        val ZERO = Vec(0.0, 0.0)
        val UP = Vec(0.0, 1.0)
        val DOWN = Vec(0.0, -1.0)
        var cursor = Vec(1.0, 1.0)
    }
}

data class Ray(val from: Vec, val name: String) {
    companion object {
        val DEFAULT = Ray(Vec(1.0, 2.0), "d")
    }
}

// the constructor has an `init` block: seen
class Counted(val n: Int) {
    init {
        order += "counted$n "
    }

    companion object {
        val ONE = Counted(1)
    }
}

// the constructed class has a companion of its own that runs code: seen
class Noisy(val v: Int) {
    companion object {
        val N = noisy()
        private fun noisy(): Int {
            order += "noisy "
            return 5
        }
    }
}

class Outer(val inner: Noisy) {
    companion object {
        val D = Outer(Noisy(1))
    }
}

fun main() {
    println(Vec(1.0, 2.0) dot Vec.UP)
    println(Vec.ZERO)
    println(Vec.DOWN)
    Vec.cursor = Vec(2.0, 2.0)
    println(Vec.cursor)
    println(Ray.DEFAULT)
    println("[$order]")
    println(Counted(5).n)
    println(Counted.ONE.n)
    println("[$order]")
    order = ""
    println(Outer.D.inner.v)
    println("[$order]")
}
