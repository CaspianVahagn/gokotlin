import go.archive.tar.newReader as tarReader
import go.archive.tar.newWriter as tarWriter
import go.bytes.Buffer
import go.bytes.newBufferString
import go.compress.gzip.newReader as gzipReader
import go.compress.gzip.newWriter as gzipWriter

// P-60: a Go package that is reached only through `import ... as` (two packages that export the same name) or through a qualified name is bound
fun main() {
    val buf = Buffer()
    val gz = gzipWriter(buf)!!
    gz.write("hello, gzip".encodeToByteArray().asList())
    gz.close()
    val back = gzipReader(newBufferString(buf.string()))!!
    val plain = go.io.readAll(back)
    println(plain.toByteArray().decodeToString())

    // a package that is named nowhere in the imports: bound through the qualified name alone
    println(go.strings.toUpper("qualified"))
    println(go.path.filepath.base("/a/b/c.txt"))

    val tarBuf = Buffer()
    val tw = tarWriter(tarBuf)!!
    tw.close()
    val tr = tarReader(tarBuf)!!
    try { tr.next() } catch (e: Throwable) { println("empty archive: ${e.message}") }
}
