// ADR-0004: a MutableList is shared by reference. What a callee, a property, a closure or another variable adds is seen by every holder.

val shared = mutableListOf(100)

fun fill(l: MutableList<Int>) {
    l.add(1)
    l.add(2)
}

fun addTo(l: MutableList<Int>, n: Int) {
    for (i in 0 until n) {
        l.add(i * 10)
    }
}

fun total(l: List<Int>): Int {
    var sum = 0
    for (x in l) {
        sum += x
    }
    return sum
}

fun make(): MutableList<Int> {
    val l = mutableListOf(7)
    l.add(8)
    return l
}

fun describe(l: List<Int>) {
    println("size " + l.size)
}

fun main() {
    // a callee's add is visible to the caller
    val xs = mutableListOf<Int>()
    fill(xs)
    println(xs.size)
    addTo(xs, 3)
    println(xs.size)
    println(total(xs))

    // two variables, one list
    val ys = xs
    ys.add(99)
    println(xs.size)
    println(xs[xs.lastIndex])

    // a property
    shared.add(101)
    fill(shared)
    println(shared.size)

    // a list that a function returns, and that it still shares with its callee
    val made = make()
    made.add(9)
    println(made.size)

    // a closure adds to the list it captured
    val captured = mutableListOf(1)
    fun grow() {
        captured.add(captured.size + 1)
    }
    grow()
    grow()
    println(captured.size)

    // a list that holds lists: the inner ones are shared too
    val grid = mutableListOf(mutableListOf(1), mutableListOf(2, 3))
    grid[0].add(4)
    val row = grid[1]
    row.add(5)
    println(grid[0].size + grid[1].size)

    // a read-only view is a plain slice
    describe(xs)
    describe(made)

    // a list that nobody else sees stays a plain slice
    val private = mutableListOf(1, 2)
    private.add(3)
    println(private.size)
}
