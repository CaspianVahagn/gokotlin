// P-872: copy visibility annotations at the wrong place
@ExposedCopyVisibility class N(val x: Int)
@ConsistentCopyVisibility data class Pub(val x: Int)
@ConsistentCopyVisibility @ExposedCopyVisibility data class Both private constructor(val x: Int)
fun main() { println(Pub(1)) }
