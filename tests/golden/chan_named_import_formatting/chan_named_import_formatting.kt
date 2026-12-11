// P-199: the hint for an import of a default-imported name is decided on the import's FIR, whatever form it takes: a trailing comment, backticks and a `;`, several lines.
import gokotlin.concurrent.Chan // Chan is in package kotlin
import gokotlin.concurrent.`go` as spawn;
import gokotlin.concurrent
    .select
import gokotlin.concurrent.seconds

fun main() {
    val c = Chan<Int>(1)
    go { c.send(1) }
    println(c.receive())
    println(2.seconds)
}
