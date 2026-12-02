import gokotlin.GoTag
import gokotlin.GoTags
import go.encoding.json.*

@GoTags("json")
data class Address(
    var city: String = "",
    @GoTag.Json(omitEmpty = true) var zip: String = "",
)

data class User(
    @GoTag.Json var name: String = "",
    @GoTag("json", "age", "omitempty") var age: Int = 0,
    @GoTag.Json("address") var address: Address = Address(),
    @GoTag.Json(omitEmpty = true) var nick: String? = null,
)

@GoTags("json")
data class Team(
    var members: List<String> = emptyList(),
    var lead: User = User(),
)

fun main() {
    val u = User("ann", 31, Address("Oslo"))
    println(marshal(u).toByteArray().decodeToString())

    val back = User()
    unmarshal("{\"name\":\"bob\",\"age\":7,\"address\":{\"city\":\"Rome\",\"zip\":\"00100\"},\"nick\":\"b\"}".encodeToByteArray().asList(), back)
    println(back)
    println(back.copy(age = 8).age)

    // round trip
    val again = User()
    unmarshal(marshal(u), again)
    println(again == u)
    println(marshal(again.copy(age = 0)).toByteArray().decodeToString())
    team()
}

fun team() {
    val t = Team(listOf("ann", "bob"), User("ann", 31, Address("Oslo")))
    println(marshal(t).toByteArray().decodeToString())
    val back = Team()
    unmarshal("{\"members\":[\"x\",\"y\",\"z\"],\"lead\":{\"name\":\"zed\"}}".encodeToByteArray().asList(), back)
    println(back.members.size)
    println(back.lead)
    println(back.members)
    println(back)
    println(back == Team(listOf("x", "y", "z"), User("zed")))
}
