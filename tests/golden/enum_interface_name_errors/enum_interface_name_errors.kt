interface N { val name: String?; val ordinal: Any }
enum class E : N { X }
fun main() { val n: N = E.X; println(n.name) }
