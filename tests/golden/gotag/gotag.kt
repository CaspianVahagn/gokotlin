import gokotlin.GoTag

data class User(
    @GoTag("json", "name") val name: String,
    @GoTag("json", "age", "omitempty") val age: Int,
    @GoTag("json", "note") @GoTag("xml", "`n`") val note: String,
    val plain: Boolean,
)

fun main() {
    val u = User("ann", 31, "x", true)
    println(u)
    println(u.copy(age = 32).age)
}
