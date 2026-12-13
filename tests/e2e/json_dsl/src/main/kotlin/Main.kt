import go.bytes.Buffer
import go.bytes.newBufferString
import go.io.Reader
import go.io.Writer
import gokotlin.GoTag
import gokotlin.GoTags
import gokotlin.json.*

// P-276: gokotlin.json end to end. Defaults survive decodeJson(target); elements of a decoded list get Go zero values.
@GoTags("json")
class Address(var city: String = "", @GoTag.Json(omitEmpty = true) var zip: String = "")

class User(
    @GoTag.Json var name: String = "anon",
    @GoTag("json", "age", "omitempty") var age: Int = 18,
    @GoTag.Json("address") var address: Address = Address("nowhere"),
)

fun readUsers(r: Reader, sink: (User) -> Unit) = r.forEachJson({ User() }) { sink(it) }

fun writeUser(w: Writer, u: User) = w.jsonEncoder { setEscapeHTML(false) }.encode(u)

fun main() {
    val u = """{"name":"ann"}""".decodeJson(User())
    println("${u.name} ${u.age} ${u.address.city}")
    println(u.toJson())
    println(u.toJsonIndented("\t"))
    val m = """{"a":"1","b":"2"}""".decodeJson(mapOf<String, String>())
    println(m.size.toString() + " " + m["b"])
    val us = """[{"name":"x"},{"age":3}]""".decodeJson(listOf<User>())
    println("${us.size} [${us[0].name}] [${us[1].name}] ${us[1].age} ${us[1].address == null}")
    println("""{"name":"b"}""".toByteArray().decodeJson(User()).name)
    println("""{"a":""".isValidJson().toString() + " " + "[]".isValidJson())
    readUsers(newBufferString("{\"name\":\"p\"}\n{\"name\":\"q\",\"age\":9}\n")) { println(it.toJson()) }
    val buf = Buffer()
    writeUser(buf, User("<t>", 1))
    print(buf.string())
    try {
        "{\"name\":".decodeJson(User())
    } catch (e: Exception) {
        println("invalid at " + (if (e is GoError) e.jsonSyntaxOffset else null))
    }
}
