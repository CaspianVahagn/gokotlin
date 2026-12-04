package api

import core.Box
import core.Color
import core.Counter
import core.Point
import core.Registry
import core.hidden
import core.parse
import core.quiet
import core.shout
import core.show
import core.counter

// Kotlin code of another package reaches every renamed declaration, and the internal one
fun describe(): String {
    counter += 2
    val c = Counter.create()
    c.inc()
    val point = Point(3, 4)
    return listOf(
        show(1), show("a"), parse("abc", true).toString(), c.n.toString(), counter.toString(),
        point.sum().toString(), Point(5).sum().toString(), "hi".shout(), "HI".quiet(),
        Box(2).map { it * 2 }.item.toString(), Box(2).transform { it + 1 }.toString(),
        Color.GREEN.name, Registry.size().toString(), hidden().toString(),
    ).joinToString(",")
}
