import go.bytes.Buffer
import go.debug.elf.File

// P-240: the Go name of a stub member (GK-061) and kotlinx's onTimeout in a select (GK-071) are unresolved with a hint to the Kotlin name
fun check(f: File, b: Buffer): String {
    println(f.FileHeader.entry)
    println(f.Machine)
    return b.String()
}

fun main() {
    val ch = Chan<Int>(1)
    select {
        onReceive(ch) { v -> println(v) }
        onTimeout(100) { println("late") }
    }
}
