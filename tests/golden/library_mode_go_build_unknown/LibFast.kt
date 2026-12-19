@file:GoBuild("gokt_fast")

package lib

import gokotlin.GoBuild

fun defaultGreeting(): String = "hi"

fun poolSize(): Int = 8

// only this variant has the defaulted parameter: the demand's helper is made by the pass of this file
class Conn(val dsn: String, val pool: Int = poolSize())
