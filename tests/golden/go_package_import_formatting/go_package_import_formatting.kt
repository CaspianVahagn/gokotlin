// P-199: a Go package imported as a qualifier is one error at the import, whatever form the import takes: a trailing comment, backticks and a `;`, an alias,
// several lines. The uses of the imported name are its consequences. P-200: each import binds its package (no qualified name is needed for that).
import go.crypto.sha256 // the hash
import go.`crypto`.md5;
import go.crypto.sha1 as s1
import go.crypto
    .sha512

fun main() {
    println(sha256.Size + md5.Size + s1.Size + sha512.Size)
}
