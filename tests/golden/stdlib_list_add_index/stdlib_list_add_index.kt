// P-116 (Q467): MutableList.add(index, element)
fun main() {
    val xs = ArrayList<String>()
    xs.add(0, "only")
    println(xs)
    xs.add(0, "first")
    xs.add(2, "last")
    xs.add(1, "middle")
    println(xs)
    println(xs.size)
    val numbers = mutableListOf(1, 2, 3)
    numbers.add(numbers.size, 4)
    numbers.add(0, 0)
    println(numbers)
    // the list that was inserted into is the one that grew
    val alias = numbers
    alias.add(1, 99)
    println(numbers)
}
