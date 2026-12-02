class Holder {
    val value: Int

    constructor(n: Int) {
        value = n
        try {
            if (n > 0) return
        } finally {
            println("init")
        }
    }
}

fun leave(n: Int): Int {
    try {
        println("body")
    } finally {
        if (n > 0) return 1
    }
    return 0
}

fun main() {
    println(leave(1))
    println(Holder(0).value)
}
