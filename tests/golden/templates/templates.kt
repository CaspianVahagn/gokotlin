fun name(): String {
    println("name")
    return "n"
}

fun num(): Int {
    println("num")
    return 7
}

fun main() {
    val x = 42
    val l = 5_000_000_000L
    val d = 1.0
    val f = 1.5f
    val c = 'c'
    val b = true
    val s = "str"
    println("x=$x l=$l d=$d f=$f c=$c b=$b s=$s")
    println("${s}${s}")
    println("sum ${x + 1} and ${"nested $x"}")
    println("\$5 costs $x")
    val raw = """line1
  line2 "q" \n $s
line3"""
    println(raw)
    println("${num()} then ${name()} then ${num()}")
    val small: Byte = 3
    val short: Short = -4
    println("$small $short")
    var i = 0
    println("a${i++}b${i++}c$i")
    println("big ${d * 1e10} tiny ${d / 1e5} third ${d / 3}")
    println("neg ${-d} zero ${d - d}")
    println(5.0)
    println(2.5 * 2)
    println(d / 4)
    println(f * 2)
    println('c')
    println(1e10)
    println("a" + x + s + 1.5 + c)
}
