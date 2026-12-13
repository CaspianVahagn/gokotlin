package app

import q.SystemClock
import r.Reporter

fun main() {
    println(Reporter(SystemClock()).report("started"))
}
