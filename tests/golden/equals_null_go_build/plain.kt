@file:GoBuild("!gokt_fast")

import gokotlin.GoBuild

class Plain { override fun equals(other: Any?) = other is Plain; override fun hashCode() = 0 }

fun make(): Any = Plain()
