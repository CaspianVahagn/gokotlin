import go.math.MaxInt32
import go.net.http.StatusOK
import go.os.O_RDONLY
import go.time.*

// P-106 (Q450): constants of named Go types are read as the Go identifier (`time.Millisecond`), so Go keeps the type; a number times such a constant is the Go product
fun main() {
    val twice = 2 * Second
    val five = Millisecond * 5
    val n = 3
    val three = n * Second
    println(twice)
    println(five)
    println(three)
    println(Second + Millisecond)
    println(twice > five)
    println(twice == Second * 2)
    println(MaxInt32)
    println(StatusOK)
    println(O_RDONLY)
    println(Hour.hours())
}
