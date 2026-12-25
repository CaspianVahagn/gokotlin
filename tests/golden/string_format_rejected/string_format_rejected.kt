// P-504 (ADR-0063): every rejected form of `format` with its position and message.
fun main() {
    val n = 3
    val name = "x"
    var f = "%d"
    println(f.format(n))
    println(String.format(name + "%d", n))
    println("%d")
    println("%d %d".format(n))
    println("%d".format(name))
    println("%d".format(1.5))
    println("%d".format(1u))
    println("%.2f".format(n))
    println("%x".format(null as Int?))
    println("%c".format(name))
    println("%b".format(n))
    println("%g".format(1.0))
    println("%S".format(name))
    println("%tY".format(n))
    println("%(d".format(n))
    println("%#x".format(n))
    println("% d".format(n))
    println("%<s".format(n))
    println("%-d".format(n))
    println("%0s".format(name))
    println("%-05d".format(n))
    println("%.2d".format(n))
    println("%5n".format())
    println("%5%".format())
    println("%0\$s".format(name))
    println("100%".format())
    println("%s".format(*arrayOf("a")))
    val g: (String) -> String = "%s"::format
    println(g)
}
