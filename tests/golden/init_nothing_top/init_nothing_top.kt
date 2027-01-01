// P-875: a top-level initialiser that never returns ends the program before `main`
fun stop(): Nothing = throw IllegalStateException("stop")
val z: Int = stop()
fun main() { println("start"); println(z) }
