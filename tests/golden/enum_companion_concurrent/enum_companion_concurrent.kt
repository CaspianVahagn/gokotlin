import go.sync.WaitGroup

// P-886: goroutines that read an entry or make a value at the same time start the companion once, and each sees it ready; run under -race
var startsOfE = 0
var startsOfV = 0

enum class E(val n: Int) {
    A(1), B(2);

    companion object {
        var total = 0

        init {
            for (e in entries) total += e.n
            startsOfE++
        }
    }
}

@JvmInline
value class V(val n: Int) {
    companion object {
        var made = 0

        init {
            made = 5
            startsOfV++
        }
    }
}

fun main() {
    val wg = WaitGroup()
    val seen = IntArray(20)
    for (i in 0..<20) {
        wg.go {
            seen[i] = if (i % 2 == 0) E.B.n + E.total else V(i).n - i + V.made
        }
    }
    wg.wait()
    println("${seen.toSet()} $startsOfE $startsOfV")
}
