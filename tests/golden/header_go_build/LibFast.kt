@file:GoBuild("gokt_fast")

package lib

import gokotlin.GoBuild

fun mode(): String = "fast"

fun limit(): Int = 100

class Conn(val dsn: String) {
    fun open(): String = "fast:" + dsn
}
