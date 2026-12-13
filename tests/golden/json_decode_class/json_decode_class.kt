// P-290: `decodeJson<T>()` of a class is a diagnostic at the call; the target form keeps the defaults
import gokotlin.json.*

class User(var name: String = "none")

fun main() {
    val u = "{}".decodeJson<User>()
    println(u.name)
}
