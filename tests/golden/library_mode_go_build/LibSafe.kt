@file:GoBuild("!gokt_fast")

package lib

import gokotlin.GoBuild

fun defaultGreeting(): String = "hello"

class Conn(val dsn: String)

// only this variant has the class: the demand's key struct is made by the pass of this file
data class SafeOnly(val id: Int)
