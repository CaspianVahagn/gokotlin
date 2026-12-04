package shapes

// golden of the multi-package case (the .packages marker): zoo extends and implements what shapes declares; the Go consumer is tests/interop/export_inherit
// P-41 (ADR-0030 #8): an open class and an interface with default bodies that classes of ANOTHER Kotlin package extend

open class Animal(val name: String) {
    open fun sound(): String = "..."
    fun describe(): String = "$name says ${sound()}"
}

interface Named {
    val label: String
    fun greet(): String = "Hello, $label"
    fun shout(): String = greet().uppercase()
}

fun introduce(a: Animal): String = a.describe()

fun welcome(n: Named): String = n.greet() + " / " + n.shout()
