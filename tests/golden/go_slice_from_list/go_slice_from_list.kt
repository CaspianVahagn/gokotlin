import go.encoding.asn1.ObjectIdentifier
import go.net.Buffers
import go.net.HardwareAddr
import go.net.IP
import go.os.stdout
import go.sort.StringSlice

// P-799 (NG-021): a defined Go slice type with methods is made from a Kotlin list (from a ByteArray for a `[]byte` type), grown with `add` and read back with `toList()`.

/** A connection that collects what it sends and writes it at once. */
class Conn {
    private val out = Buffers()

    fun send(text: String) {
        out.add(text.encodeToByteArray())
    }

    fun next(): ByteArray {
        send("next ")
        return "last\n".encodeToByteArray()
    }

    // `next()` adds to the same slice before its result is added
    fun sendNext() {
        out.add(next())
    }

    fun flush(): String {
        out.writeTo(stdout)
        return "left: ${out.size}"
    }
}

interface Sink {
    fun put(s: String)
}

fun words(vararg s: String): StringSlice {
    val w = StringSlice()
    for (x in s) w.add(x)
    return w
}

fun sorted(xs: List<String>): List<String> {
    val s = StringSlice(xs)
    s.sort()
    return s.toList()
}

fun withDefault(s: StringSlice = StringSlice(listOf("default"))) = s.size

fun main() {
    Buffers(listOf("hello\n".encodeToByteArray())).writeTo(stdout)

    // `writeTo` consumes the Buffers and sets its elements to nil: the list keeps its own
    val chunks = listOf("one ".encodeToByteArray(), "two ".encodeToByteArray())
    val b = Buffers(chunks)
    b.add("three\n".encodeToByteArray())
    println(b.size)
    println(b.writeTo(stdout))
    println("${b.size} ${b.isEmpty()} ${chunks.map { it.decodeToString() }}")

    // the byte arrays are shared, not copied
    val shared = Buffers(chunks)
    chunks[0][0] = 'O'.code.toByte()
    println(shared.toList().map { it.decodeToString() })

    val conn = Conn()
    conn.send("a ")
    conn.sendNext()
    println(conn.flush())

    // a List does not change with the Go slice, a MutableList neither
    val xs = listOf("c", "a", "b")
    println("${sorted(xs)} $xs")
    val m = mutableListOf("y", "x")
    val s = StringSlice(m)
    m.add("later")
    s.add("z")
    s.sort()
    println("$m ${s.toList()}")
    val back = s.toList()
    s[0] = "changed"
    println("$back ${s[0]}")

    println(ObjectIdentifier(listOf(1, 2, 840)).string())
    println(ObjectIdentifier(xs.map { it.length }).string())
    val ip = IP(byteArrayOf(10, 0, 0, 1))
    println("${ip.string()} ${ip.toByteArray().size}")
    val mac = byteArrayOf(1, 2, 3)
    val addr = HardwareAddr(mac)
    mac[2] = 4
    println(addr.string())

    // positions
    println("${StringSlice(emptyList()).size} ${withDefault()} ${withDefault(words("p", "q"))}")
    var v = StringSlice(xs)
    v.add("d")
    v = if (xs.isEmpty()) StringSlice() else StringSlice(listOf("new"))
    v.add("end")
    println(v.toList())
    val maybe: StringSlice? = if (xs.size == 3) StringSlice(xs) else null
    println(maybe?.toList())
    val any: Any = StringSlice(xs)
    println("${any is StringSlice} ${(any as StringSlice).size}")
    println(listOf(StringSlice(xs), words("w")).map { it.size })
    val applied = StringSlice().apply {
        add("in")
        add("apply")
    }
    println(applied.toList())

    // captured by a lambda and by an object
    val seen = StringSlice()
    xs.forEach { seen.add(it) }
    val put: (String) -> Unit = { seen.add(it) }
    put("lambda")
    val sink = object : Sink {
        override fun put(s: String) {
            seen.add(s)
        }
    }
    sink.put("object")
    println(seen.toList())
}
