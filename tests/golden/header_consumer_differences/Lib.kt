package lib

// P-198c (ADR-0045, "Amended in P-198c"): what a program compiles to against this file's header, beside the compile of both sources

// the header records that this table is a Go array (`array=4`, ADR-0056), read by the program through the inlined bodies
@PublishedApi
internal val TABLE = IntArray(4)

@PublishedApi
internal val NAMES = arrayOf("a", "b")

inline fun lookup(i: Int): Int = TABLE[i] + TABLE.size

inline fun all(): List<Int> = TABLE.toList()

inline fun firstName(): String = NAMES[0]

// documented difference: a private const is not in the header, so the program's const of the same name is no longer folded where it is read
private const val HIDDEN = 7
const val SHOWN = 8

// documented difference: the private members are not in the header, so a subclass of the program keeps the names `secret` and `helper` (different Go
// names anyway: an unexported Go name belongs to its package)
open class Base {
    private val secret = 1
    private fun helper() = 2
    open fun reveal() = secret + helper()
}
