@file:GoBuild("gokt_fast")

import gokotlin.GoBuild

class Fast { override fun equals(other: Any?) = other == null; override fun hashCode() = 0 }

fun make(): Any = Fast()
