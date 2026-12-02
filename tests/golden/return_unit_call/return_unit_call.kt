fun note(s: String) {
    println("note: $s")
}

fun check(n: Int?) {
    val v = n ?: return note("no value")
    println("value $v")
}

fun early(flag: Boolean) {
    if (flag) return note("early")
    println("late")
}

fun main() {
    check(null)
    check(3)
    early(true)
    early(false)
}
