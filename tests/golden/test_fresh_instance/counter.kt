// the code under test
class Tally {
    var total = 0
    fun add(n: Int) {
        total += n
    }
}

fun main() {
    val t = Tally()
    t.add(2)
    println(t.total)
}
