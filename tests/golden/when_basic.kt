fun noisy(n: Int): Int {
    println("eval")
    return n
}

fun small(x: Int): String {
    when (x) {
        1, 2 -> return "one-two"
        3 -> return "three"
        else -> return "many"
    }
}

fun word(s: String): Int {
    val n = when (s) {
        "a", "b" -> 1
        "c" -> 2
        else -> 0
    }
    return n
}

fun kind(c: Char): String {
    when (c) {
        'a', 'e', 'i', 'o', 'u' -> return "vowel"
        ' ' -> return "space"
    }
    return "other"
}

// the first matching branch wins; Go would reject the repeated cases
fun first(x: Int): String {
    return when (x) {
        1 -> "first"
        1, 2 -> "second"
        2 -> "never"
        else -> "else"
    }
}

fun bucket(x: Int): String {
    return when (x) {
        in 1..5 -> "low"
        in 6 until 10 -> "mid"
        !in 0..100 -> "outside"
        else -> "high"
    }
}

// not all branches are constants: a chain on the same subject
fun mixed(x: Int): String {
    return when (x) {
        0 -> "zero"
        in 1..9 -> "digit"
        else -> "big"
    }
}

fun doubles(d: Double): String {
    return when (d) {
        1.5 -> "one and a half"
        2.5 -> "two and a half"
        else -> "other"
    }
}

// subject with side effects is evaluated exactly once
fun once(n: Int): String {
    return when (noisy(n)) {
        1 -> "one"
        2 -> "two"
        else -> "more"
    }
}

fun bound(): String {
    return when (val v = noisy(8) * 2) {
        in 0..5 -> "small"
        in 6..20 -> "medium"
        else -> "large"
    }
}

// break and continue inside a switch still leave / continue the loop
fun loop(): Int {
    var i = 0
    var sum = 0
    while (true) {
        i = i + 1
        when (i) {
            2 -> continue
            5 -> break
            else -> sum = sum + i
        }
    }
    return sum
}

fun main() {
    println(small(1))
    println(small(2))
    println(small(3))
    println(small(9))
    println(word("b"))
    println(word("c"))
    println(word("z"))
    println(kind('e'))
    println(kind(' '))
    println(kind('x'))
    println(first(1))
    println(first(2))
    println(first(3))
    println(bucket(3))
    println(bucket(7))
    println(bucket(500))
    println(bucket(50))
    println(mixed(0))
    println(mixed(5))
    println(mixed(50))
    println(doubles(2.5))
    println(doubles(3.5))
    println(once(1))
    println(once(2))
    println(once(3))
    println(bound())
    println(loop())
}
