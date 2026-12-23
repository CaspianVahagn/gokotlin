import go.example.com.opts.*
import go.time.Duration
import go.time.Millisecond
import go.time.Second
import go.time.times

// P-442 (MQ-014, MQ-010, MQ-015): Go fields and results that are pointers to numbers, and named slices

class Double_ : Waiter {
    override fun wait(base: Duration?): Duration? = if (base == null) null else base + base
}

fun ttl(p: Props): String {
    val e = p.expiry
    return if (e != null) "ttl ${e + 1u}" else "no ttl"
}

fun main() {
    val p = Props()
    println(p.text())
    println("${p.expiry} ${p.timeout == null} ${p.level == null}")

    // set: a value of the program, a constant, a computed value
    p.expiry = 60u
    p.max = 10u
    p.qoS = 2u
    p.size = -5L
    p.offset = -7
    p.addr = 9uL
    p.wide = 18446744073709551615uL
    p.count = 3
    p.ratio = 0.5f
    p.timeout = 1500 * Millisecond
    p.level = High
    println(p.text())

    // read: null checks, elvis, !!, arithmetic, equality
    println(ttl(p))
    println((p.expiry ?: 0u) + 1u)
    println(p.max!! + 1u)
    println(p.offset!! - 1)
    println(p.offset?.plus(100))
    println(p.expiry == 60u)
    println(p.expiry != null)
    println(p.offset == -7)
    println(p.timeout!!.toLong())
    println("${p.expiry} ${p.offset} ${p.size} ${p.addr}")

    // a variable, a nullable variable, another field: a copy of the number
    var n = 7u
    p.expiry = n
    n = 8u
    val q = Props()
    q.expiry = p.expiry
    p.bump()
    println("$n ${p.expiry} ${q.expiry} ${p.timeout!!.toLong()}")
    val none: UInt? = if (n > 100u) 1u else null
    p.expiry = none
    p.max = null
    p.offset = null
    p.timeout = null
    p.level = null
    println(p.text())
    println(ttl(p))
    p.expiry = p.expiry?.plus(1u) ?: 40u
    println(p.expiry)

    default = 5u
    println(default)
    default = null
    println(default == null)

    // results
    println("${expiry32(0u)} ${expiry32(4294967295u)}")
    println(offset32(12)?.plus(1))
    println(try { "${offset32(-1)}" } catch (e: GoError) { "failed: ${e.message}" })
    val (first, name) = both(3u)
    println("$first $name")
    println(wait(Duration(0)) == null)
    val w = wait(2 * Second)
    println(w!!.toLong())

    // a `var` goes by address, as for `*int`
    var d = 1 * Second
    addWait(d, 500 * Millisecond)
    println(d.toLong())
    println(sumWaits(listOf(1 * Second, null, d)).toLong())
    p.waits = mutableListOf(2 * Second, null)
    println("${p.waits.size} ${p.waits[0]!!.toLong()} ${p.waits[1] == null}")

    // a named slice as a result, by pointer and by value
    var u = p.user
    u = u.add("k", "v")!!
    u.add("a", "b")
    println(u.text())
    p.user = u.with("c", "d")
    p.user.add("e", "f")
    println("${p.user.text()}")
    println(p.header == null)
    val h = Header()
    h.set("x", "y")
    p.header = h
    println(p.header!!["x"])

    println(ask(Double_(), 3 * Second))
    println(ask(Double_(), null))
}
