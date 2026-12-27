package holders

// names of the program that are also names of the Go packages
class Names(val strings: StringBuilder, val sync: Int)
fun strings(b: StringBuilder, strings: Int): StringBuilder { val sync = strings + 1; return if (sync > 1) b else b }
data class Buffers(val all: List<StringBuilder>, val byName: Map<String, StringBuilder>)
