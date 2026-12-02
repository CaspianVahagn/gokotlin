import gokotlin.GoTag
import gokotlin.GoTags
import gokotlin.GoTagNaming
import go.reflect.*

// @GoTags (P-20): one name under several keys, class-level defaults named by a policy, per-key overrides, a preset annotation

class Props(
    @GoTags("json", "yaml", "toml") val title: String,
    @GoTags("json", "yaml", name = "id", omitEmpty = true) val key: Long,
    @GoTags("json", naming = GoTagNaming.SnakeCase) val listenAddr: String,
)

@GoTags("json", "yaml", "toml", naming = GoTagNaming.SnakeCase)
class ServerConfig(
    val listenAddr: String,
    @GoTag.Json("port") val portNumber: Int,
    @GoTag.Json(skip = true) val secret: String,
    @GoTag("db", "server_secret") val dbSecret: String,
    val httpURL: String,
    private val hidden: String,
) {
    fun hiddenLength() = hidden.length
}

@GoTags("json", naming = GoTagNaming.KebabCase) class Kebab(val listenAddr: String, val maxConns: Int)
@GoTags("json", naming = GoTagNaming.PascalCase) class Pascal(val listenAddr: String, val httpURL: String)
@GoTags("json", naming = GoTagNaming.LowerCase) class Lower(val listenAddr: String, val maxConns: Int)
@GoTags("json", naming = GoTagNaming.AsWritten) class Written(val listenAddr: String, val maxConns: Int)
@GoTags("json", omitEmpty = true) class Omit(val note: String, @GoTag.Json("n2") val other: String)

// a project preset: the annotation carries the tags
@GoTags("json", "yaml", "toml", naming = GoTagNaming.SnakeCase)
annotation class ConfigTags

@ConfigTags class DbConfig(val maxConns: Int, val userID: String)

val keys = listOf("json", "yaml", "toml", "db")

fun show(label: String, t: Type) {
    println(label)
    for (i in 0 until t.numField()) {
        val f = t.field(i)
        val parts = mutableListOf<String>()
        for (k in keys) {
            val v = f.tag.get(k)
            if (v != "") parts.add("$k=$v")
        }
        println("  ${f.name}: ${parts.joinToString(" ")}")
    }
}

fun main() {
    show("Props", typeOf(Props("", 0L, ""))!!.elem()!!)
    show("ServerConfig", typeOf(ServerConfig("", 0, "", "", "", "x"))!!.elem()!!)
    show("Kebab", typeOf(Kebab("", 0))!!.elem()!!)
    show("Pascal", typeOf(Pascal("", ""))!!.elem()!!)
    show("Lower", typeOf(Lower("", 0))!!.elem()!!)
    show("Written", typeOf(Written("", 0))!!.elem()!!)
    show("Omit", typeOf(Omit("", ""))!!.elem()!!)
    show("DbConfig", typeOf(DbConfig(0, ""))!!.elem()!!)
}
