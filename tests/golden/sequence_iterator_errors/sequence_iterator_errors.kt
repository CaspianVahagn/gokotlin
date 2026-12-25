// P-505 (ADR-0023): `iterator()` of a sequence by hand is an error that names the ways out; an iterator over Go's `iter.Pull` would have to be stopped.
fun main() {
    val it = sequence { yield(1) }.iterator()
    println(it.next())
}
