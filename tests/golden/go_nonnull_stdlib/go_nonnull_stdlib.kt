import go.bufio.newScanner
import go.crypto.aes.newCipher
import go.crypto.cipher.newGCM
import go.crypto.hmac.`new` as newHmac
import go.crypto.sha256.`new` as newSha256
import go.encoding.base32.hexEncoding
import go.encoding.base64.rawURLEncoding
import go.encoding.base64.stdEncoding
import go.encoding.hex.encodeToString
import go.io.readAllResult
import go.net.http.httptest.newRecorder
import go.net.http.httptest.newRequest
import go.net.http.maxBytesReader
import go.os.mkdirTemp
import go.os.readDir
import go.os.removeAll
import go.os.stderr
import go.os.stdin
import go.os.stdout
import go.os.writeFile
import go.strings.newReader

// P-236 (GK-058, GK-063, GK-075, ADR-0048 amendment): the standard library symbols that are never nil need no `!!` (trusted since P-320: no check, except
// `rt.NonNil` at each read of the field `Request.url`), the entries of `os.ReadDir` are non-null, `Request.url` is non-null, and a `[]byte` parameter takes null (Go's nil slice).
fun main() {
    // the standard files and the encodings: package variables
    println(stdin.name())
    println(stdout.name())
    println(rawURLEncoding.encodeToString(byteArrayOf(-5, -1, 0)))
    println(hexEncoding.encodeToString("hi".encodeToByteArray()))
    // a `!!` left over from before compiles (a warning: unnecessary non-null assertion)
    println(stdEncoding!!.encodeToString("ok".encodeToByteArray()))
    println(stderr!!.name())

    // a constructor of the list: bufio.NewScanner of a strings.Reader, and of stdin without `!!`
    val lines = newScanner(newReader("one\ntwo"))
    while (lines.scan()) println(lines.text())
    val input = newScanner(stdin)
    println(input.err() == null)

    // hmac.New is a hash.Hash; Sum(nil) is `sum(null)`
    val mac = newHmac({ newSha256() }, "key".encodeToByteArray())
    mac.write("message".encodeToByteArray())
    println(encodeToString(mac.sum(null)))

    // AEAD.Seal / Open append to dst: null is Go's nil (the first sentence of the doc says "appends")
    val gcm = newGCM(newCipher("0123456789abcdef".encodeToByteArray()))
    val nonce = ByteArray(gcm.nonceSize())
    val aad = "hdr".encodeToByteArray()
    val sealed = gcm.seal(null, nonce, "secret".encodeToByteArray(), aad)
    println(encodeToString(sealed))
    println(gcm.open(null, nonce, sealed, aad).decodeToString())

    // a []byte parameter of a function takes null: hex.EncodeToString(nil) is ""
    val none: ByteArray? = null
    println("[" + encodeToString(none) + "]")
    println(encodeToString(if (aad.size > 1) aad else null))

    // the entries of os.ReadDir: List<DirEntry>, trusted (P-320)
    val dir = mkdirTemp("", "gokotlin-p236")
    writeFile("$dir/b.txt", "b".encodeToByteArray(), go.os.FileMode(420))
    writeFile("$dir/a.txt", null, go.os.FileMode(420))
    for (e in readDir(dir)) println(e.name() + " " + e.isDir())
    println(readDir(dir).map { it.name() }.joinToString(","))
    removeAll(dir)

    // httptest: NewRequest is a non-null *Request, its URL field is non-null; MaxBytesReader is a non-null ReadCloser
    val req = newRequest("POST", "/items?limit=5", newReader("hello world"))
    println(req.url.path + " " + req.url.query().get("limit"))
    val rec = newRecorder()
    val body = readAllResult(maxBytesReader(rec, req.body, 5L))
    println(body.isFailure)
    println(body.exceptionOrNull()?.message)
}
