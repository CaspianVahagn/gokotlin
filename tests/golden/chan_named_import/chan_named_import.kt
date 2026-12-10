import gokotlin.concurrent.Chan
import gokotlin.concurrent.go as spawn
import gokotlin.concurrent.seconds

// P-180 (GK-044): `Chan`, `go`, `defer` and `select` are declared in package `kotlin` and need no import. An import of them from
// `gokotlin.concurrent` (where the DSL lives) is unresolved; the error says that no import is needed (with an alias: the import that works).
fun main() {
    val c = Chan<Int>(1)
    go { c.send(1) }
    println(c.receive())
    println(2.seconds)
}
