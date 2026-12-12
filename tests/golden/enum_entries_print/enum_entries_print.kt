// P-256 (Q608): `entries` of an enum is a List: it prints as Kotlin prints a list (`[PLACED, PAID]`), not as Go's fmt prints a slice
enum class OrderStatus { PLACED, PAID, SHIPPED, DELIVERED }

fun describe(statuses: List<OrderStatus>): String = "${statuses.size} statuses: $statuses"

fun main() {
    println(OrderStatus.entries)
    print(OrderStatus.entries)
    println()
    println("all: ${OrderStatus.entries}")
    println(OrderStatus.entries.toString())
    println(OrderStatus.entries.joinToString())
    println(OrderStatus.entries.joinToString(" -> ") { it.name.lowercase() })
    println(OrderStatus.values().toList())
    println(OrderStatus.values().contentToString())
    println(describe(OrderStatus.entries))
    val shipped = listOf(OrderStatus.SHIPPED, OrderStatus.DELIVERED)
    println(shipped)
    println(OrderStatus.entries.filter { it.ordinal >= 2 } == shipped)
    println(OrderStatus.entries == OrderStatus.values().toList())
    val anything: Any = OrderStatus.entries
    println(anything)
    println(listOf(OrderStatus.entries, shipped))
    println(OrderStatus.PAID)
}
