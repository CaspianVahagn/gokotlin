// P-165 (GK-028), P-295 (ADR-0051): what a Go package qualifier does not cover. A package with no function, variable or constant (`hash`: types only) has no qualifier,
// so `import go.hash` is one diagnostic at the import with the two forms that work, not the unresolved uses of `hash` too. A type is not a member of the qualifier: the hint
// is its import. Two packages of the same name conflict as Kotlin imports do: the hint is an alias, and the uses of the name are not reported again.
import go.crypto.rand
import go.encoding.json
import go.hash
import go.math.rand

fun main() {
    val h: hash.Hash? = null
    val d: json.Decoder? = null
    println(json.Encoder(null) != null)
    println(rand.intn(1))
    println(h == null && d == null)
}
