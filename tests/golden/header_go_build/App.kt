package app

import lib.Conn
import lib.describe
import lib.twiceMode

fun main() {
    println(describe())
    println(twiceMode())
    println(Conn("db").open())
    println(banner())
}
