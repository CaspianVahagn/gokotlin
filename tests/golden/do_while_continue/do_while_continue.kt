// continue in a do-while loop reaches the condition (Q42)

// the condition reads only what is outside of the body: it stays in the loop header
fun skipOdd(): Int {
    var i = 0
    var sum = 0
    do {
        i++
        if (i % 2 == 1) continue
        sum += i
    } while (i < 10)
    return sum
}

// the condition reads a variable of the body
fun countDown(start: Int): Int {
    var n = start
    var steps = 0
    do {
        val next = n - 1
        n = next
        if (n % 3 == 0) continue
        steps++
    } while (next > 0)
    return steps
}

// a variable declared after the continue is in a block of its own
fun afterContinue(limit: Int): Int {
    var i = 0
    var total = 0
    do {
        i++
        if (i == 3) continue
        val sq = i * i
        total += sq
    } while (i < limit && total < 1000)
    return total
}

// the condition reads a variable of the body, and a variable is declared after the continue
fun blockAfter(limit: Int): Int {
    var i = 0
    var total = 0
    do {
        i++
        val half = i / 2
        if (i == 3) continue
        val sq = i * i
        total += sq + half
    } while (half < limit)
    return total
}

// a labeled outer loop and a continue of the inner one: a call in an `&&` of a nested lambda-free form, and a labeled outer loop
fun nested(): Int {
    var count = 0
    var i = 0
    outer@ while (i < 3) {
        i++
        var j = 0
        do {
            j++
            if (j == 2) continue
            if (i == 2) continue@outer
            count += j
        } while (j < 4)
    }
    return count
}

// continue inside a try closure
fun inTry(): Int {
    var i = 0
    var ok = 0
    do {
        i++
        try {
            if (i % 2 == 0) continue
            ok++
        } finally {
            ok += 10
        }
    } while (i < 5)
    return ok
}

fun main() {
    println(skipOdd())
    println(countDown(10))
    println(afterContinue(6))
    println(blockAfter(3))
    println(nested())
    println(inTry())
}
