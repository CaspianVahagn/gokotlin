class Point(val x: Int, var y: Int) {
    fun len() = x + y
    fun shift(dx: Int, dy: Int) {
        y += dy
        println("shift " + dx)
    }
}

class Counter(start: Int) {
    var count: Int = start
    val doubled: Int
        get() = count * 2
    var label: String = "a"
        get() = field + "!"
        set(v) { field = v + "?" }

    init { println("init 1: start=" + start + " count=" + count) }

    val next = count + 1

    init {
        println("init 2: next=" + next)
        count = count + 10
    }

    private var secret = 7

    fun inc() { count++ }
    fun reveal() = secret
    private fun hidden() = secret * 2
    fun callHidden() = hidden()
}

fun main() {
    val p = Point(1, 2)
    p.y = 5
    p.y++
    p.y += 2
    println(p.x)
    println(p.y)
    println(p.len())
    p.shift(3, 4)
    println(p.len())

    val c = Counter(3)
    println(c.count)
    println(c.next)
    c.inc()
    println(c.count)
    println(c.doubled)
    println(c.label)
    c.label = "z"
    println(c.label)
    println(c.reveal())
    println(c.callHidden())
}
