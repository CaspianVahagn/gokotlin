// NG-007 (P-446): a property tag without a name keeps the class's naming and adds its options
import go.encoding.json.marshal
import gokotlin.GoTag
import gokotlin.GoTagNaming
import gokotlin.GoTags

@GoTags("json", naming = GoTagNaming.SnakeCase)
class Info(var serverId: String = "a", @GoTag.Json(omitEmpty = true) var clientId: Long = 3)

fun main() {
    println(marshal(Info()).decodeToString())
    println(marshal(Info(clientId = 0)).decodeToString())
}
