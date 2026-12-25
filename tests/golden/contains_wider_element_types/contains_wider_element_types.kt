// P-513: the lookups with a wider or nullable element for enums, data classes, classes, interfaces, arrays and sequences; receiver and element are evaluated once.
enum class Color { RED, GREEN, BLUE }
data class P(val a: Int, val b: String)
class C(val n: Int)
interface Animal
data class Dog(val n: Int) : Animal
class Cat : Animal
class Puppy(val n: Int) : Animal

fun <T> say(t: T): T { println("eval $t"); return t }
fun <T : Any> has(xs: List<T>, x: T?) = x in xs
fun <T : Any> at(xs: List<T>, x: T?) = xs.indexOf(x)
fun <K : Any, V> look(m: Map<K, V>, k: K?) = m[k]

fun main() {
    more()
    val i: Int? = 2
    val n: Int? = null
    val s: String? = "b"
    val c: Color? = Color.GREEN
    val nc: Color? = null
    val p: P? = P(1, "x")
    val np: P? = null
    val k = C(1)
    val ck: C? = k
    val nk: C? = null

    val strings = listOf("a", "b", "b")
    println("${s in strings} ${strings.indexOf(s)} ${strings.lastIndexOf(s)} ${s !in strings}")
    val colors = listOf(Color.RED, Color.GREEN)
    println("${c in colors} ${nc in colors} ${colors.indexOf(c)} ${colors.indexOf(nc)} ${colors.lastIndexOf(c)}")
    val ps = listOf(P(1, "x"), P(2, "y"))
    println("${p in ps} ${np in ps} ${ps.indexOf(p)} ${ps.lastIndexOf(np)}")
    val cs = listOf(k, C(2))
    println("${ck in cs} ${nk in cs} ${cs.indexOf(ck)} ${cs.lastIndexOf(nk)}")

    val colorSet = setOf(Color.GREEN)
    val pSet = setOf(P(1, "x"))
    val cSet = setOf(k)
    println("${c in colorSet} ${nc in colorSet} ${p in pSet} ${np in pSet} ${ck in cSet} ${nk in cSet}")
    val pm = mapOf(P(1, "x") to 1)
    val em = mapOf(Color.GREEN to "g")
    val cm = mapOf(k to "k")
    println("${p in pm} ${np in pm} ${pm[p]} ${pm[np]} ${pm.containsKey(p)}")
    println("${em[c]} ${em[nc]} ${cm[ck]} ${cm[nk]} ${ck in cm}")
    val sm = mapOf("a" to 1, "b" to 2)
    println("${s in sm} ${sm[s]} ${sm.containsKey(s)} ${sm.containsValue(i)} ${sm.containsValue(n)}")

    val mc = mutableListOf(Color.RED, Color.GREEN)
    println("${mc.remove(nc)} ${mc.remove(c)} $mc")
    val mset = mutableSetOf(P(1, "x"), P(2, "y"))
    mset.remove(np); mset.remove(p); println(mset.size)
    val mmap = mutableMapOf("b" to 1)
    mmap.remove(n?.toString()); mmap.remove(s); println(mmap)

    val arr = arrayOf("a", "b")
    println("${s in arr} ${arr.indexOf(s)} ${arr.lastIndexOf(null as String?)}")
    println("${i in sequenceOf(1, 2)} ${n in sequenceOf(1, 2)}")
    println("${null as String? in strings} ${strings.indexOf(null as String?)}")

    val dogs = listOf(Dog(1), Dog(2))
    val a1: Animal = Dog(2)
    val a2: Animal = Cat()
    val a3: Animal? = null
    println("${a1 in dogs} ${a2 in dogs} ${a3 in dogs} ${dogs.indexOf(a1)}")
    val any: Any? = "a"
    val num: Any = 5
    println("${any in strings} ${num in strings} ${num in listOf(5)}")
    val nullable: List<String?> = listOf("a", null)
    val o: Any? = null
    println("${o in nullable} ${nullable.indexOf(o)} ${any in nullable}")

    println(say(i) in say(listOf(1, 2)))
    println(say(listOf("a")).indexOf(say(s)))
    println(say(mapOf(2 to "two"))[say(n)])
    println(say(i) !in say(setOf(1, 2)))
    var v: Int? = 1
    println(v in listOf(1))
    v = n
    println(v in listOf(1))
    println(listOf<Int?>(1, null, 2).filter { it in listOf(2) })
    println(has(listOf(1), null).toString() + has(listOf(1), 1) + at(strings, s) + look(sm, s) + look(sm, null))
    when (i) {
        in listOf(1, 2) -> println("in")
        else -> println("out")
    }
    when (n) {
        !in setOf(1, 2) -> println("out")
        else -> println("in")
    }
    if (s != null && s in strings) println("smart")
}

inline fun inl(x: () -> Int?) = x() in listOf(1, 2)
fun more() {
    val a: Animal = Dog(1)
    val da = arrayOf(Dog(1))
    println("${a in da} ${da.indexOf(a)} ${da.lastIndexOf(a)}")
    println("${a in sequenceOf(Dog(1))} ${a in setOf(Dog(1))} ${a in mapOf(Dog(1) to 1)}")
    println(mapOf(1 to Dog(1)).containsValue(a))
    val k: Any? = 1
    val m = mapOf(1 to "x")
    println("${m[k]} ${k in m} ${m.containsKey(k)}")
    println(inl { println("run"); 2 })
    println(inl { null })
    val l = mutableListOf(1, 2, 2)
    val y: Int? = 2
    l.remove(y)
    println(l)
    val w: Number = 2
    println("${w in l} ${l.indexOf(w)} ${l.remove(w)} $l")
}
