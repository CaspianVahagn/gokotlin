// P-452: Kotlin's `MutableMap` cannot share a Go `map[K]Struct` (its values are pointers): any use of the field as one is reported, never a silent copy.
import go.go.ast.Ident
import go.go.types.Info
import go.go.types.Instance

fun change(m: MutableMap<Ident, Instance>) {
    m.clear()
}

class Holder(val m: MutableMap<Ident, Instance>)

fun result(info: Info): MutableMap<Ident, Instance> = info.instances

fun main() {
    val info = Info()
    change(info.instances)
    Holder(info.instances)
    result(info)
    var m = info.instances
    m.clear()
    val maybe: Info? = info
    val n = maybe?.instances
    n?.clear()
    println(info.instances == Info().instances)
    // a read-only `Map` is a snapshot, a local `val` the Go map itself
    val snapshot: Map<Ident, Instance> = info.instances
    val same = info.instances
    println(snapshot.size + same.size)
}
