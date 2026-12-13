// P-295 (GK-028, ADR-0051): a Go package as a qualifier. `import go.crypto.sha256` names the package: its functions, variables and constants are `sha256.new()`,
// `sha256.sum256(..)`, `sha256.Size`, and the Go is the package's own `sha256.New()`, with no object and no extra declaration.
import go.crypto.rand as crand
import go.crypto.sha256
import go.`encoding`.hex; // backticks, a `;` and a comment: the import binds its package all the same (P-200)
import go.encoding.json
import go.encoding.json as js
import go.encoding.xml.marshal
import go.math.rand
import go
    .strings

// a local declared after a qualified call hides the qualifier from there on in Kotlin; in Go it is renamed so that it does not hide the package (Q161)
fun shout(s: String): String {
    val up = strings.toUpper(s)
    val strings = "$up!"
    return strings
}

fun main() {
    val h = sha256.new()!!
    h.write("abc".encodeToByteArray())
    println(hex.encodeToString(h.sum(null)))
    println(hex.encodeToString(sha256.sum256("abc".encodeToByteArray())) == hex.encodeToString(h.sum(null)))
    println(sha256.Size + sha256.BlockSize)

    // json.marshal next to the member import of the clashing xml.Marshal, and the same package through an alias
    println(json.marshal(listOf(1, 2, 3)).decodeToString())
    println(marshal("hi").decodeToString())
    println(js.marshal(mapOf("k" to "v")).decodeToString())

    // math/rand as `rand`, crypto/rand as `crand`: both Go packages are named rand
    println(rand.intn(1))
    val buf = ByteArray(8)
    println(crand.read(buf))
    println(crand.reader != null)

    println(shout("go"))
}
