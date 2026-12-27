package app

import lib.Calm
import lib.Holder
import lib.Loud
import lib.Named
import lib.Point
import lib.Quiet
import lib.Same
import lib.Shape
import lib.hidden

fun line(make: (MutableList<String>) -> String) = println(make(mutableListOf()))

fun main() {
    line { log -> val a = Loud(log); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a: Shape = Loud(log); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a: Any = Loud(log); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a: Named = hidden(log); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a = Holder(Loud(log)); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a = Same(log); val b = Same(log); "$log ${if (a == b) 1 else 2} $log" }
    // no temporary: the header says nothing about these
    line { log -> val a: Calm = Point(1, 2); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a = Quiet(3); "$a ${if (log.size > 0) "after" else "before"}" }
}
