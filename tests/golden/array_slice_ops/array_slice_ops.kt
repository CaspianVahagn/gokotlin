// P-146 (Q53): the slice operations of Array<T> and the primitive arrays run the List code over asList().
fun main(args: Array<String>) {
    val rest = args.drop(1)
    println(rest.size)
    println(args.take(1))
    println(args.dropLast(1))
    println(args.takeLast(1))

    val names = arrayOf("ada", "grace", "linus", "ken")
    println(names.drop(1))
    println(names.take(2))
    println(names.dropLast(1))
    println(names.takeLast(2))
    println(names.drop(10))
    println(names.takeLast(-1))
    println(names.first())
    println(names.last())
    println(names.firstOrNull())
    println(names.lastOrNull())

    val nums = intArrayOf(10, 20, 30, 40, 50)
    println(nums.drop(2))
    println(nums.take(-3))
    println(nums.dropLast(2))
    println(nums.takeLast(2))
    println(nums.first() + nums.last())

    val empty = IntArray(0)
    println(empty.firstOrNull())
    println(empty.lastOrNull())
    println(empty.drop(1))

    val flags = booleanArrayOf(true, false)
    println(flags.takeLast(1))
    val bytes = byteArrayOf(1, 2, 3)
    val doubles = doubleArrayOf(1.5, 2.5)
    println(doubles.dropLast(1))
}
