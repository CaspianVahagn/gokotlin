// Q199: the rest of the array API: copyOf(newSize) of an Array<T> (Array<T?>), sort, sorted, sum, toTypedArray, copyInto, asList.
class Item(val n: Int) : Comparable<Item> {
    override fun compareTo(other: Item): Int = n - other.n
    override fun toString(): String = "Item($n)"
}

fun main() {
    val names = arrayOf("b", "a", "c")
    val longer = names.copyOf(5)
    println(longer.size)
    println(longer[0])
    println(longer[4])
    val shorter = names.copyOf(2)
    println(shorter.contentToString())
    val items = arrayOf(Item(1), Item(2))
    val moreItems = items.copyOf(3)
    println(moreItems[2])
    println(moreItems[1])

    val ints = intArrayOf(5, 3, 9, 1)
    println(ints.sorted())
    println(ints.contentToString())
    ints.sort()
    println(ints.contentToString())
    println(ints.sum())
    val doubles = doubleArrayOf(2.5, -1.0, 0.5)
    doubles.sort()
    println(doubles.contentToString())
    println(doubles.sum())
    val longs = longArrayOf(4L, 2L)
    longs.sort()
    println(longs.contentToString())
    println(longs.sum())
    println(byteArrayOf(1, 2, 3).sum())
    println(intArrayOf().sorted())
    println(IntArray(0).sum())

    names.sort()
    println(names.contentToString())
    println(names.sorted())
    val boxed = arrayOf(3, 1, 2)
    println(boxed.sum())
    println(arrayOf(1.5, 2.5).sum())
    val unordered = arrayOf(Item(9), Item(4))
    unordered.sort()
    println(unordered.contentToString())
    println(unordered.sorted())

    val list = listOf(1, 2, 3)
    val array = list.toTypedArray()
    array[0] = 100
    println(list)
    println(array.contentToString())
    println(listOf("a", "b").toTypedArray().size)
    println(listOf(1.5, 2.5).toDoubleArray().contentToString())
    println(listOf<String>().toTypedArray().size)

    val target = IntArray(5)
    val result = intArrayOf(1, 2, 3).copyInto(target, 1)
    println(target.contentToString())
    println(result.contentEquals(target))
    intArrayOf(7, 8, 9).copyInto(target, 0, 1, 3)
    println(target.contentToString())
    val shift = intArrayOf(1, 2, 3, 4)
    shift.copyInto(shift, 1, 0, 3)
    println(shift.contentToString())
    val dest = arrayOf("-", "-", "-")
    arrayOf("x", "y").copyInto(dest, 1)
    println(dest.contentToString())

    val view = ints.asList()
    println(view)
    ints[0] = 42
    println(view)
    println(arrayOf("p", "q").asList())
    println(doubleArrayOf(1.0).asList().size)
}
