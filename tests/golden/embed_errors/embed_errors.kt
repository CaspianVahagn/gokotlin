import gokotlin.GoEmbed
import gokotlin.embedded

// P-117: what @GoEmbed accepts is a top-level val of String, ByteArray or go.embed.FS whose initializer is embedded()

@GoEmbed("a.txt")
var notVal: String = embedded()

@GoEmbed("a.txt")
val wrongType: Int = embedded()

@GoEmbed("a.txt")
val nullable: String? = embedded()

@GoEmbed("a.txt")
val wrongInit: String = "text"

@GoEmbed("a.txt", "b.txt")
val twoFiles: String = embedded()

@GoEmbed
val noPattern: String = embedded()

class Holder {
    @GoEmbed("a.txt")
    val member: String = embedded()
}

fun main() {
    println(notVal)
}
