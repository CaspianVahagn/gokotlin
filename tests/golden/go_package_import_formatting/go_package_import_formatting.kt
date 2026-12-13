// P-199: a Go package imported as a qualifier that it does not have (P-295: a package with types only, `hash`, `encoding`) is one error at the import, whatever form the
// import takes: a trailing comment, backticks and a `;`, an alias, several lines. The uses of the imported name are its consequences. P-200: each import binds its package.
import go.hash // the hash
import go.`encoding`;
import go.hash as h
import go
    .encoding as enc

fun main() {
    val a: hash.Hash? = null
    val b: encoding.TextMarshaler? = null
    val c: h.Hash32? = null
    val d: enc.TextUnmarshaler? = null
    println(a == null && b == null && c == null && d == null)
}
