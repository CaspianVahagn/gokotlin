import gokotlin.GoTag
import go.encoding.json.*

data class Address(
    @GoTag("json:\"city\"") var city: String = "",
    @GoTag("json:\"zip,omitempty\"") var zip: String = "",
)

data class User(
    @GoTag("json:\"name\"") var name: String = "",
    @GoTag("json:\"age,omitempty\"") var age: Int = 0,
    @GoTag("json:\"address\"") var address: Address = Address(),
    @GoTag("json:\"nick,omitempty\"") var nick: String? = null,
)

// a data class with a List field has no toString / equals yet (Q169): a plain class carries the list
class Team(
    @GoTag("json:\"members\"") var members: List<String> = emptyList(),
    @GoTag("json:\"lead\"") var lead: User = User(),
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
}
