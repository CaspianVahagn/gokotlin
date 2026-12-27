package lib

// P-693: the header of a library says which types may hide a `toString` or `equals` that writes, also for a class that it does not name
interface Shape

class Loud(val log: MutableList<String>) : Shape {
    override fun toString(): String {
        log.add("text")
        return "L${log.size}"
    }
}

/** Not in the header. */
private class Hidden(val log: MutableList<String>) : Named {
    override fun toString(): String {
        log.add("text")
        return "H${log.size}"
    }
}

interface Named

fun hidden(log: MutableList<String>): Named = Hidden(log)

class Same(val log: MutableList<String>) {
    override fun equals(other: Any?): Boolean {
        log.add("equals")
        return other is Same
    }

    override fun hashCode() = 1
}

data class Holder(val value: Any)

class Quiet(val n: Int) {
    override fun toString() = "Q$n"
}
