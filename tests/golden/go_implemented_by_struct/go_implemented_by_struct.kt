import go.net.http.File
import go.os.createTemp
import go.os.remove

// P-75: os.File is a struct that satisfies net/http.File by pointer receiver (http imports os, os cannot name the interface), so it is passed as one
fun describe(f: File): Long = f.stat()!!.size()

fun main() {
    val file = createTemp("", "gokt")!!
    file.writeString("hello")
    file.seek(0L, 0)
    println(describe(file))
    val asHttp: File = file
    println(asHttp.stat()!!.size())
    asHttp.close()
    remove(file.name())
}
