typealias UserId = Int
typealias Names = List<String>
typealias Handler<T> = (T) -> String

class User(val id: UserId, val name: String)

fun describe(id: UserId): String = "user " + id

fun names(users: List<User>): Names = users.map { it.name }

fun apply(h: Handler<Int>, v: Int): String = h(v)

fun main() {
    val u = User(7, "ann")
    println(describe(u.id))
    println(names(listOf(u, User(8, "bob"))))
    println(apply({ "n=" + it }, 3))
}
