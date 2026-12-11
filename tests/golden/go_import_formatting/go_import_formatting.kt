// P-200: an import binds its Go package whatever form the directive takes: a trailing comment, a `;`, backticked names, a directive over several lines,
// an indented one, two on one line, an alias. No other name of the file reaches these packages, so each is bound through its directive alone.
import go.strings.toUpper // a trailing comment
import go.unicode.utf8.runeCountInString;
import go.crypto.`md5`.`new` as newMd5
import go.compress
    .gzip.newWriter
import go.encoding.hex.encodeToString as hexOf /* a block comment */
    import go.strconv.quote
import go.bytes.Buffer; import go.path.`filepath`.`ext` as extOf

fun main() {
    println(toUpper("trailing comment"))
    println(runeCountInString("héllo"))
    val h = newMd5()!!
    h.write("abc".encodeToByteArray())
    println(hexOf(h.sum(null)))
    val buf = Buffer()
    val gz = newWriter(buf)
    gz.write("over two lines".encodeToByteArray())
    gz.close()
    println(hexOf(buf.bytes().copyOfRange(0, 2)))
    println(quote("indented"))
    println(extOf("two/on/one.line"))
    // a qualified name over several lines binds its package too
    println(go
        .path
        .base("/a/b/c.txt"))
    // a name in a comment or a string binds nothing: "go.os.Args"
}
