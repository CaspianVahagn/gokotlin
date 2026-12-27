import go.example.com.shop.*

// P-746 (ADR-0054): data that a Go read hands over together with io.EOF is kept also where the stub's slice is nullable (`read(p: ByteArray?)`), which it is
// for a package whose API does not name io. Every method of the rule, on a struct and on a Go interface: the data first, then the EOF on the next call.

fun after(read: () -> Unit) {
    try {
        read()
    } catch (e: GoError) {
        println("then: " + e.message)
    }
}

fun main() {
    val buf = ByteArray(4)
    val r = newChunks("dat", 2)
    println("read: ${r.read(buf)} ${buf.decodeToString(0, 2)}")
    println("read: ${r.read(buf)} ${buf.decodeToString(0, 1)}")
    after { r.read(buf) }

    println("readAt: ${newChunks("hello", 8).readAt(buf, 3L)} ${buf.decodeToString(0, 2)}")

    val lines = Lines()
    println("readString: " + lines.readString('\n'.code.toUByte()))
    after { lines.readString('\n'.code.toUByte()) }
    val bytes = Lines()
    println("readBytes: " + bytes.readBytes('\n'.code.toUByte()).decodeToString())
    after { bytes.readBytes('\n'.code.toUByte()) }
    val slices = Slices()
    println("readSlice: " + slices.readSlice('\n'.code.toUByte()).decodeToString())
    after { slices.readSlice('\n'.code.toUByte()) }

    // the Go interface: the throwing form, the `fResult` twin, a `try` compiled as an error check
    val s = newSource("abc")!!
    println("interface: ${s.read(buf)} ${buf.decodeToString(0, 3)}")
    after { s.read(buf) }
    val twin = newSource("xy")!!
    println("twin: ${twin.readResult(buf).getOrNull()} then ${twin.readResult(buf).isFailure}")
    val checked = newChunks("ok", 8)
    while (true) {
        var n = 0
        try {
            n = checked.read(buf)
        } catch (e: GoError) {
            println("checked: end")
            break
        }
        println("checked: $n " + buf.decodeToString(0, n))
    }
    // the twin of a struct method, and a parameter that is null
    val st = newChunks("zz", 8)
    println("struct twin: ${st.readResult(buf).getOrNull()} then ${st.readResult(buf).isFailure}")
    after { newChunks("", 1).read(null) }
}
