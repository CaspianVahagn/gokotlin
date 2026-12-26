import go.example.com.lib.base.Dot
import go.example.com.lib.base.Point
import go.example.com.lib.shapes.*

/** The Go type is written out here: `*shapes.Buffer`, not the internal type that it names. */
class Shelf(var last: Buffer?) {
    fun put(b: Buffer?): Buffer? {
        val before = last
        last = b
        return before
    }
}

class Brush(val shelf: Shelf) : Painter {
    override fun paint(b: Buffer, at: Far): OwnAlias {
        shelf.put(b)
        val o = newOwn()
        o.n = sizeOf(b) * 100 + at.sum()
        return o
    }
}

fun first(bs: List<Buffer>): Buffer? = bs.firstOrNull()

fun describe(x: Any?): String = when (x) {
    is Buffer -> "buffer ${sizeOf(x)}"
    is Secret -> "secret ${codeOf(x)}"
    is Point -> "point ${x.x},${x.y}"
    else -> "other"
}

fun main() {
    // the alias and its type are one type
    val own: Own = newOwn()
    println(own.n)
    println(own.with(4).with(5).n)

    val far: Point = newFar(1, 2)!!
    val moved: Dot? = move(far, 10)
    println("${moved?.sum()} ${move(null, 1) == null}")

    val shelf = Shelf(null)
    println(shelf.put(newBuffer(3)) == null)
    println(sizeOf(shelf.put(openBuffer("four"))))
    println(sizeOf(shelf.last))
    println(sizeOf(null))
    println(openBufferResult("").isFailure)
    println(eachBuffer(buffers(4)) { b -> sizeOf(b) * 2 })
    println(sizeOf(first(buffers(2))))
    println(codeOf(newSecret(42)))
    println(listOf(newBuffer(1), newSecret(2), far, 5).map { describe(it) })

    println("${newText("ab")} ${shout("ab")} ${shout(null)}")
    val row = mutableListOf(5, 6)
    grow(row)
    println(row)
    println(newTicks(4)?.twice())

    val swapped = swap(newInts(1, 2))
    println("${swapped.a} ${swapped.b}")

    val h = newHolder()
    println("${h.own?.n} ${h.far == null} ${sizeOf(h.buffer)} ${h.name}")
    h.far = moved
    h.buffer = newBuffer(8)
    h.name = "name"
    println("${h.far?.x} ${sizeOf(h.buffer)} ${h.name}")

    val badge = newBadge("chief")
    badge.n = 6
    println("${badge.title} ${badge.n} ${badge.with(1)?.n}")

    println(run(Brush(shelf)))
    println(sizeOf(shelf.last))
    canvas()
}
