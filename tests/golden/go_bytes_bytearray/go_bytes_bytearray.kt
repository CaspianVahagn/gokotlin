// P-166 (GK-036): a Go []byte is a ByteArray in every position of a stub, the same Go slice ([]int8): the JVM idioms compile and nothing is copied at the call
import go.bytes.Buffer
import go.bytes.join
import go.bytes.splitSeq
import go.crypto.sha256.sum256
import go.encoding.json.marshal
import go.encoding.json.unmarshal
import go.encoding.pem.Block
import go.encoding.pem.encodeToMemory
import go.regexp.mustCompile
import go.strings.newReader
import gokotlin.GoTags

@GoTags("json")
data class Point(var x: Int = 0, var y: Int = 0)

fun main() {
    // a parameter: json.Unmarshal(data []byte, v any) takes the array of toByteArray() ([]byte(s) in Go)
    val p = Point()
    unmarshal("""{"x": 3, "y": 4}""".toByteArray(), p)
    println("${p.x} ${p.y}")

    // a result: json.Marshal returns ([]byte, error); String(...) and decodeToString() read it
    val data = marshal(p)
    println(String(data))
    println(data.decodeToString() == String(data))

    // a method parameter: Buffer.Write(p []byte)
    val w = Buffer()
    w.write("hello ".toByteArray())
    w.write(byteArrayOf(103, 111))
    println(w.string())

    // a buffer that Go fills: Read(p []byte) writes into the array itself
    val r = newReader("abcdef")
    val buf = ByteArray(4)
    val n = r.read(buf)
    println("$n ${buf.decodeToString()}")
    var vowels = 0
    for (b in buf) if (b.toInt() == 97 || b.toInt() == 101) vowels++
    println("vowels $vowels")

    // a field: Block.Bytes reads as the Go field's memory and takes a ByteArray
    val block = Block()
    block.type = "NOTE"
    block.bytes = "gokotlin".toByteArray()
    block.bytes[0] = 71
    println(block.bytes.decodeToString())
    print(String(encodeToMemory(block)))

    // a function value func([]byte) []byte
    val re = mustCompile("[a-z]+")
    println(re.replaceAllFunc("ab 12 cd".toByteArray()) { word -> word.reversedArray() }.decodeToString())

    // [N]byte: sha256.Sum256 returns a [32]byte, a ByteArray copy
    println(sum256("abc".toByteArray()).size)

    // [][]byte is a List<ByteArray>, iter.Seq[[]byte] a Sequence<ByteArray>
    println(join(listOf("a".toByteArray(), "b".toByteArray()), ",".toByteArray()).decodeToString())
    for (part in splitSeq("x-y-z".toByteArray(), "-".toByteArray())) print(part.decodeToString() + " ")
    println()

    // the List<Byte> helpers stay: bytes(), List<Byte>.decodeToString(), asList() (the same memory), toByteArray() (a copy)
    println("hi".bytes().decodeToString() + " " + buf.asList().size + " " + "hi".bytes().toByteArray().size)
}
