class Upper {
    operator fun getValue(owner: Any?, property: Any?): String = "u"
}

class Holder {
    val s: String by Upper()
}

val top: Int by lazy { 1 }

fun main() {
    println(Holder().s)
    println(top)
}
