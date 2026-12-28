@file:GoBuild("gokt_fast")

import gokotlin.GoBuild

fun more() { val h: Hooks<Unit> = Log(); h.named(arrayOf({ println("fast") })) }
