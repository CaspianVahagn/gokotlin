import gokotlin.GoTag
import gokotlin.GoTagRaw
import go.reflect.*

// every form of @GoTag without escaping (P-20): key/name form, options, repeated keys, typed shortcuts, escape hatch
class Tagged(
    @GoTag("json", "id") val id: Long,
    @GoTag("json", "title", "omitempty") val title: String,
    @GoTag("db", "title") @GoTag("binding", "required") val dbTitle: String,
    @GoTag("json") val sameName: String,
    @GoTag.Json val plain: String,
    @GoTag.Json("renamed", omitEmpty = true, string = true) val numeric: Long,
    @GoTag.Json(skip = true) val secret: String,
    @GoTag.Json("zero", omitZero = true) val zero: Int,
    @GoTag.Xml("item", attr = true) val item: String,
    @GoTag.Xml(chardata = true) val body: String,
    @GoTag.Yaml("y", flow = true) val yamlName: String,
    @GoTag.Toml("t", omitEmpty = true) val tomlName: String,
    @GoTag.Db("created_at") val createdAt: String,
    @GoTag.Form("q") val query: String,
    @GoTag.Binding("required", "min=1") val count: Int,
    @GoTag.Validate("email") val mail: String,
    @GoTag.Json("a\"b\\c") @GoTag.Db("with space") val tricky: String,
    @GoTag("json", "note") @GoTagRaw("custom:\"raw\"") val raw: String,
)

val keys = listOf("json", "db", "binding", "xml", "yaml", "toml", "form", "validate", "custom")

// reflect.StructTag.Get parses the written tag back: the names with quotes and backslashes round-trip
fun main() {
    val t = typeOf(Tagged(0L, "", "", "", "", 0L, "", 0, "", "", "", "", "", "", 0, "", "", ""))!!.elem()!!
    for (i in 0 until t.numField()) {
        val f = t.field(i)
        val parts = mutableListOf<String>()
        for (k in keys) {
            val v = f.tag.get(k)
            if (v != "") parts.add("$k=$v")
        }
        println("${f.name}: ${parts.joinToString(" ")}")
    }
    println(t.field(16).tag)
}
