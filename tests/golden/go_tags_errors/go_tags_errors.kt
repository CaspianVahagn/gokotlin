import gokotlin.GoTag
import gokotlin.GoTags

class Dup(
    @GoTag("json", "id") @GoTag.Json("other") val id: Long,
    @GoTags("json", "yaml") @GoTag("yaml", "y") @GoTag("yaml", "z") val name: String,
)

class Old(
    @GoTag("json:\"id\"") val id: Long,
)

@GoTags("json", "json")
class ClassDup(val a: Int)

@GoTags("json")
class NoFields(private val a: Int)

fun main() {
    println(Dup(1, "x").id)
}
