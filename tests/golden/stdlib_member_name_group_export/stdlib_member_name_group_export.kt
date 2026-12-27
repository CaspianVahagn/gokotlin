// P-697: the exported names of a class that is AutoCloseable and of the interface that shares its close()
import gokotlin.GoName

interface Shut { fun close() }

class Both : AutoCloseable, Shut { override fun close() { println("Both closed") } }

open class Base { fun close() { println("Base closed") } }
class Derived : Base(), AutoCloseable

// no class of the group is AutoCloseable: @GoName names it as before
interface Door { @GoName("Shut") fun close() }
class Wood : Door { override fun close() { println("Wood closed") } }

fun main() {
    val a: AutoCloseable = Both()
    a.close()
    val s: Shut = Both()
    s.close()
    Derived().use { println("use") }
    val d: Door = Wood()
    d.close()
}
