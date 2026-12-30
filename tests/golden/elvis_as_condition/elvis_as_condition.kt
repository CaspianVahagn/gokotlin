// P-833: `x ?: y` of a `Boolean?` as a condition, where the inliner knows that `x` is not null: the condition is the Boolean, not a pointer
var log = ""

fun logged(name: String, b: Boolean): Boolean { log += name; return b }

fun main() {
    var x = 1
    if (true.takeIf { e -> e } ?: run { x = 2; false }) println(x)
    if (false.takeIf { e -> e } ?: run { x = 2; false }) println(x) else println("else $x")
    if (false.takeIf { e -> e } ?: run { x = 3; true }) println(x) else println("else $x")
    when {
        true.takeIf { e -> e } ?: run { x = 4; false } -> println("when $x")
        else -> println("other $x")
    }
    val flag = x > 2
    if (flag.takeIf { it } ?: run { x = 5; false }) println("a $x") else println("b $x")
    if (flag.takeUnless { it } ?: run { x = 6; false }) println("a $x") else println("b $x")
    while (true.takeIf { x < 9 } ?: false) x++
    println(x)
    println(!(true.takeIf { it } ?: false))
    println((true.takeIf { it } ?: false) && flag)
    println(true.xor(true.takeIf { it } ?: false))
    if (logged("p", true).takeIf { e -> e } ?: logged("q", false)) println(log)
    if (logged("r", false).takeIf { e -> e } ?: logged("s", true)) println(log)
    println((5.takeIf { true } ?: 3) + 2)
    println(("s".takeIf { true } ?: "tt").length)
}
