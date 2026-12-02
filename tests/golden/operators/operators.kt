class Vec(val x: Int, val y: Int) : Comparable<Vec> {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y)
    operator fun times(k: Int) = Vec(x * k, y * k)
    operator fun unaryMinus() = Vec(-x, -y)
    override fun compareTo(other: Vec): Int = (x * x + y * y) - (other.x * other.x + other.y * other.y)
    override fun toString() = "(" + x + ", " + y + ")"
    operator fun component1() = x
    operator fun component2() = y
}

class Slots {
    var a = 0
    var b = 0
    operator fun get(i: Int): Int = if (i == 0) a else b
    operator fun set(i: Int, v: Int) {
        if (i == 0) a = v else b = v
    }
}

class Acc(var total: Int) {
    operator fun plusAssign(n: Int) {
        total += n
    }
}

class Counter(val n: Int) {
    operator fun inc(): Counter = Counter(n + 1)
}

class Pair2(val first: Int, val second: Int) {
    operator fun invoke(k: Int): Int = first * k + second
    operator fun contains(k: Int): Boolean = k == first || k == second
}

class Countdown(val from: Int) {
    operator fun iterator(): CountIt = CountIt(from)
}

class CountIt(var left: Int) {
    operator fun hasNext(): Boolean = left > 0
    operator fun next(): Int {
        left--
        return left
    }
}

operator fun Int.times(v: Vec): Vec = v * this

fun main() {
    val a = Vec(1, 2)
    val b = Vec(3, 4)
    println(a + b)
    println(b - a)
    println(a * 3)
    println(2 * a)
    println(-a)
    println(a < b)
    println(a > b)
    val s = Slots()
    s[0] = 5
    s[1] += 2
    println(s[0] + s[1])
    var i = 0
    s[i++] += 10
    println(s[0])
    println(i)
    val p = Pair2(1, 2)
    println(p(10))
    println(3 in p)
    println(2 in p)
    println(9 !in p)
    for (x in Countdown(3)) println(x)
    val (c1, c2) = b
    println(c1 + c2)
    val acc = Acc(0)
    acc += 5
    acc += 6
    println(acc.total)
    var c = Vec(0, 0)
    c += a
    println(c)
    var k = Counter(1)
    k++
    println(k.n)
}
