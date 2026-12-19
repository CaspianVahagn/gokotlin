@file:GoBuild("!gokt_fast")

package lib

import gokotlin.GoBuild

fun mode(): String = "safe"

fun limit(): Int = 10

// one class per variant, the same constructor; a member only this variant has
class Conn(val dsn: String) {
    fun open(): String = "safe:" + dsn + "/" + retries()

    fun retries(): Int = 3
}
