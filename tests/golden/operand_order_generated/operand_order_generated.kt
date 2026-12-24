// P-476: argument lists made at random from calls that change everything, reads and constants (some of the many that the ticket was checked with). Each list is
// evaluated twice from the same state: as written, and one operand per statement in Kotlin's order. The program prints the lists whose results or calls differ: none.
class A(var x: Int) {
    val arr = intArrayOf(10)
    val xs = mutableListOf(20)
    val m = mutableMapOf("k" to 30)

    fun bump(): Int {
        x++
        arr[0] += 2
        xs[0] += 3
        xs.add(x)
        m["k"] = x * 4
        top += 5
        return x
    }

    fun self(): A {
        bump()
        return this
    }

    fun f(p: Int, q: Int, r: Int): String = "m$p/$q/$r"
}

class Eff(a: A) { val v = a.bump() }
class T(val p: Int, val q: Int, val r: Int) { fun text(): String = "t$p/$q/$r" }

var top = 0
var different = 0

fun e(a: A): Int = a.bump()
fun g(a: A): Int = a.bump() * 2
fun f(p: Int, q: Int, r: Int): String = "$p/$q/$r"
fun many(vararg p: Int): String = p.joinToString("/")
inline fun inl(p: Int, q: Int, r: Int): String = "i$p/$q/$r"

fun same(id: Int, written: () -> String, inOrder: () -> String) {
    top = 0
    val got = written()
    top = 0
    val want = inOrder()
    if (got == want) return
    different++
    println("$id: $got, in order $want")
}

fun list0() {
    same(0, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = f(7, e(a), inc())
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = 7
            val o1 = e(a)
            val o2 = inc()
            val r = f(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list1() {
    same(1, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = f(r = n, p = Eff(a).v, q = inc())
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o2 = n
            val o0 = Eff(a).v
            val o1 = inc()
            val r = f(r = o2, p = o0, q = o1)
            "$r ${a.x} $n"
        })
}

fun list2() {
    same(2, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = T(inc(), a.self().x, g(a)).text()
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = inc()
            val o1 = a.self().x
            val o2 = g(a)
            val r = T(o0, o1, o2).text()
            "$r ${a.x} $n"
        })
}

fun list3() {
    same(3, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = a.self().f(a.xs.size, e(a), e(a))
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val b = a.self()
            val o0 = a.xs.size
            val o1 = e(a)
            val o2 = e(a)
            val r = b.f(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list4() {
    same(4, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "${a.xs[0]}/${g(a)}/${e(a)}"
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.xs[0]
            val o1 = g(a)
            val o2 = e(a)
            val r = "${o0}/${o1}/${o2}"
            "$r ${a.x} $n"
        })
}

fun list5() {
    same(5, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = many(g(a), a.self().x, a.self().x)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = g(a)
            val o1 = a.self().x
            val o2 = a.self().x
            val r = many(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list6() {
    same(6, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = listOf(7, n, k).joinToString("/")
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = 7
            val o1 = n
            val o2 = k
            val r = listOf(o0, o1, o2).joinToString("/")
            "$r ${a.x} $n"
        })
}

fun list7() {
    same(7, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "" + ((a.self().x) + (a.xs.size) * 100 + (e(a)) * 10000)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.self().x
            val o1 = a.xs.size
            val o2 = e(a)
            val r = "" + ((o0) + (o1) * 100 + (o2) * 10000)
            "$r ${a.x} $n"
        })
}

fun list8() {
    same(8, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "" + ((inc()) > 1 && (Eff(a).v) > 2 || (n) > 3)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            var c = inc() > 1
            if (c) c = Eff(a).v > 2
            if (!c) c = n > 3
            val r = "" + c
            "$r ${a.x} $n"
        })
}

fun list9() {
    same(9, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = inl(Eff(a).v, Eff(a).v, a.arr[0])
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = Eff(a).v
            val o1 = Eff(a).v
            val o2 = a.arr[0]
            val r = inl(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list10() {
    same(10, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val fn = { p: Int, q: Int, r: Int -> "l$p/$q/$r" }
            val r = fn(a.x, a.arr[0], a.x)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val fn = { p: Int, q: Int, r: Int -> "l$p/$q/$r" }
            val o0 = a.x
            val o1 = a.arr[0]
            val o2 = a.x
            val r = fn(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list11() {
    same(11, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "" + mapOf(1 to a.x + n, 2 to a.self().x, 3 to k)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.x + n
            val o1 = a.self().x
            val o2 = k
            val r = "" + mapOf(1 to o0, 2 to o1, 3 to o2)
            "$r ${a.x} $n"
        })
}

fun list12() {
    same(12, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = f(g(a), top, e(a))
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = g(a)
            val o1 = top
            val o2 = e(a)
            val r = f(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list13() {
    same(13, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = f(r = k, p = a.x + n, q = a.xs[0])
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o2 = k
            val o0 = a.x + n
            val o1 = a.xs[0]
            val r = f(r = o2, p = o0, q = o1)
            "$r ${a.x} $n"
        })
}

fun list14() {
    same(14, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = T(g(a), a.arr[0], a.x + n).text()
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = g(a)
            val o1 = a.arr[0]
            val o2 = a.x + n
            val r = T(o0, o1, o2).text()
            "$r ${a.x} $n"
        })
}

fun list15() {
    same(15, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = a.self().f(a.xs[0], k, a.m["k"]!!)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val b = a.self()
            val o0 = a.xs[0]
            val o1 = k
            val o2 = a.m["k"]!!
            val r = b.f(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list16() {
    same(16, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "${g(a)}/${7}/${g(a)}"
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = g(a)
            val o1 = 7
            val o2 = g(a)
            val r = "${o0}/${o1}/${o2}"
            "$r ${a.x} $n"
        })
}

fun list17() {
    same(17, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = many(Eff(a).v, e(a), 7)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = Eff(a).v
            val o1 = e(a)
            val o2 = 7
            val r = many(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list18() {
    same(18, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = listOf(a.self().x, g(a), Eff(a).v).joinToString("/")
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.self().x
            val o1 = g(a)
            val o2 = Eff(a).v
            val r = listOf(o0, o1, o2).joinToString("/")
            "$r ${a.x} $n"
        })
}

fun list19() {
    same(19, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "" + ((a.self().x) + (g(a)) * 100 + (a.self().x) * 10000)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.self().x
            val o1 = g(a)
            val o2 = a.self().x
            val r = "" + ((o0) + (o1) * 100 + (o2) * 10000)
            "$r ${a.x} $n"
        })
}

fun list20() {
    same(20, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "" + ((a.xs.size) > 1 && (inc()) > 2 || (n) > 3)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            var c = a.xs.size > 1
            if (c) c = inc() > 2
            if (!c) c = n > 3
            val r = "" + c
            "$r ${a.x} $n"
        })
}

fun list21() {
    same(21, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = inl(a.x, a.arr[0], a.m["k"]!!)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.x
            val o1 = a.arr[0]
            val o2 = a.m["k"]!!
            val r = inl(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list22() {
    same(22, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val fn = { p: Int, q: Int, r: Int -> "l$p/$q/$r" }
            val r = fn(a.self().x, top, a.m["k"]!!)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val fn = { p: Int, q: Int, r: Int -> "l$p/$q/$r" }
            val o0 = a.self().x
            val o1 = top
            val o2 = a.m["k"]!!
            val r = fn(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list23() {
    same(23, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "" + mapOf(1 to a.self().x, 2 to n, 3 to inc())
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.self().x
            val o1 = n
            val o2 = inc()
            val r = "" + mapOf(1 to o0, 2 to o1, 3 to o2)
            "$r ${a.x} $n"
        })
}

fun list24() {
    same(24, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = f(a.x + n, e(a), a.self().x)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.x + n
            val o1 = e(a)
            val o2 = a.self().x
            val r = f(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list25() {
    same(25, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = f(r = e(a), p = Eff(a).v, q = a.xs.size)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o2 = e(a)
            val o0 = Eff(a).v
            val o1 = a.xs.size
            val r = f(r = o2, p = o0, q = o1)
            "$r ${a.x} $n"
        })
}

fun list26() {
    same(26, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = T(e(a), a.xs.size, a.self().x).text()
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = e(a)
            val o1 = a.xs.size
            val o2 = a.self().x
            val r = T(o0, o1, o2).text()
            "$r ${a.x} $n"
        })
}

fun list27() {
    same(27, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = a.self().f(a.m["k"]!!, g(a), a.arr[0])
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val b = a.self()
            val o0 = a.m["k"]!!
            val o1 = g(a)
            val o2 = a.arr[0]
            val r = b.f(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list28() {
    same(28, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "${a.x}/${inc()}/${e(a)}"
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.x
            val o1 = inc()
            val o2 = e(a)
            val r = "${o0}/${o1}/${o2}"
            "$r ${a.x} $n"
        })
}

fun list29() {
    same(29, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = many(a.arr[0], a.x, g(a))
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.arr[0]
            val o1 = a.x
            val o2 = g(a)
            val r = many(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list30() {
    same(30, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = listOf(n, e(a), a.xs.size).joinToString("/")
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = n
            val o1 = e(a)
            val o2 = a.xs.size
            val r = listOf(o0, o1, o2).joinToString("/")
            "$r ${a.x} $n"
        })
}

fun list31() {
    same(31, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "" + ((a.arr[0]) + (7) * 100 + (n) * 10000)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = a.arr[0]
            val o1 = 7
            val o2 = n
            val r = "" + ((o0) + (o1) * 100 + (o2) * 10000)
            "$r ${a.x} $n"
        })
}

fun list32() {
    same(32, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "" + ((a.x) > 1 && (a.arr[0]) > 2 || (Eff(a).v) > 3)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            var c = a.x > 1
            if (c) c = a.arr[0] > 2
            if (!c) c = Eff(a).v > 3
            val r = "" + c
            "$r ${a.x} $n"
        })
}

fun list33() {
    same(33, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = inl(g(a), a.m["k"]!!, k)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = g(a)
            val o1 = a.m["k"]!!
            val o2 = k
            val r = inl(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list34() {
    same(34, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val fn = { p: Int, q: Int, r: Int -> "l$p/$q/$r" }
            val r = fn(Eff(a).v, Eff(a).v, a.self().x)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val fn = { p: Int, q: Int, r: Int -> "l$p/$q/$r" }
            val o0 = Eff(a).v
            val o1 = Eff(a).v
            val o2 = a.self().x
            val r = fn(o0, o1, o2)
            "$r ${a.x} $n"
        })
}

fun list35() {
    same(35, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val r = "" + mapOf(1 to e(a), 2 to a.m["k"]!!, 3 to a.self().x)
            "$r ${a.x} $n"
        }, {
            val a = A(0)
            val k = 3
            var n = 0
            val inc = { n += 3; a.x++; n }
            val o0 = e(a)
            val o1 = a.m["k"]!!
            val o2 = a.self().x
            val r = "" + mapOf(1 to o0, 2 to o1, 3 to o2)
            "$r ${a.x} $n"
        })
}

fun main() {
    list0()
    list1()
    list2()
    list3()
    list4()
    list5()
    list6()
    list7()
    list8()
    list9()
    list10()
    list11()
    list12()
    list13()
    list14()
    list15()
    list16()
    list17()
    list18()
    list19()
    list20()
    list21()
    list22()
    list23()
    list24()
    list25()
    list26()
    list27()
    list28()
    list29()
    list30()
    list31()
    list32()
    list33()
    list34()
    list35()
    println("36 lists, $different different")
}
