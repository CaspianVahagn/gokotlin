package lib

// P-230: the helper of a default of a generic class needs the class's type argument, which a star-projected receiver does not have: reported, not wrong Go

class Box<T>(val items: List<T>) {
    private val count = 1
    fun take(n: Int = count): Int = n
}
