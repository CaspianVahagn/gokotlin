package lib

// P-693: nothing here writes, so the header of this file says nothing about it
interface Calm

class Point(val x: Int, val y: Int) : Calm {
    override fun toString() = "($x, $y)"
}
