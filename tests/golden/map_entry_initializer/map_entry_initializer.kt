// P-847: the value of a map entry is live in the initializer of a property too: at the top level, of an object, a companion object, an enum entry and a class

interface R { fun read(): String }

fun one() = mutableMapOf(1 to "x")

val top = one()
val mapped = top.map { e -> top[1] = "w"; e.value }
val filtered = top.filter { e -> top[1] = "v"; e.value == "v" }
val indexed = top.entries.mapIndexed { i, e -> top[1] = "u"; "$i${e.value}" }
val lazily = top.asSequence().map { e -> top[1] = "t"; e.value }.toList()
val objects = top.map { e -> val o = object : R { override fun read() = e.value }; top[1] = "s"; o.read() }
val nested = top.map { e -> top.map { f -> top[1] = "r"; f.value + e.value } }
val removed = top.map { e -> top[1] = "q"; top.remove(1); e.value }
val unwritten = one().map { e -> e.value }

object Holder {
    val m = one()
    val r = m.map { e -> m[1] = "w"; e.value }
    val s = m.asSequence().map { e -> m[1] = "v"; e.value }.toList()
}

class Comp { companion object { val m = one(); val r = m.mapValues { e -> m[1] = "w"; e.value } } }

enum class Kind(val s: String) { A(one().let { m -> m.map { e -> m[1] = "w"; e.value }.joinToString() }) }

class Owner(val m: MutableMap<Int, String>) {
    val a = m.asSequence().map { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; o }.toList().map { it.read() }
    val b = m.asSequence().map { e -> val o = object : R { override fun read() = e.value }; m[1] = "v"; o }.toList().map { it.read() }
    val c: List<String>
    init {
        m[1] = "x"
        c = m.asSequence().map { e -> m[1] = "u"; e.value }.toList()
    }
}

fun main() {
    println("$mapped $filtered $indexed $lazily $objects $nested $removed $unwritten $top")
    println("${Holder.r} ${Holder.s} ${Comp.r} ${Kind.A.s}")
    val o = Owner(one())
    println("${o.a} ${o.b} ${o.c}")
}
