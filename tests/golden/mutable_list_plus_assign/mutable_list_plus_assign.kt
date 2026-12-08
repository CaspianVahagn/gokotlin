fun main() {
    val ms = mutableListOf(1)
    ms += 2
    ms += listOf(3, 4)
    ms -= 1
    println(ms)
    var ro = listOf("a")
    ro += "b"
    println(ro)
}
