package app

import lib.Base
import lib.Shut

class Both : AutoCloseable, Shut { override fun close() { println("Both closed") } }
class Derived : Base(), AutoCloseable

fun main() {
    val a: AutoCloseable = Both()
    a.close()
    val s: Shut = Both()
    s.close()
    Derived().use { println("use") }
    val b: Base = Derived()
    b.close()
}
