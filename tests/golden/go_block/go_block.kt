import gokotlin.sync.WaitGroup

// three goroutines each write their own element; the wait orders the reads after the writes (S5-05)
fun main() {
    val wg = WaitGroup()
    val squares = mutableListOf(0, 0, 0)
    for (i in 0..2) {
        wg.add(1)
        go {
            defer { wg.done() }
            squares[i] = i * i
        }
    }
    wg.wait()
    println(squares[0])
    println(squares[1])
    println(squares[2])
}
