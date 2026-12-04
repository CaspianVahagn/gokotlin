import go.io.fs.FileMode
import go.net.http.Client
import go.os.*
import go.syscall.Signal
import go.time.*

// P-64: a value of a named Go integer type is made from a number by a constructor-like call (the Go conversion), read back by toInt() / toLong(), and calculated with
fun main() {
    val dir = mkdirTemp("", "gokt")
    val path = dir + "/f.txt"
    writeFile(path, "hi".encodeToByteArray().asList(), FileMode(0b110100100))
    println(stat(path)!!.mode().toInt())
    chmod(path, FileMode(0x1A0))
    println(stat(path)!!.mode().perm().toLong())
    removeAll(dir)

    val timeout = Second * 30
    println(timeout)
    val n = 3
    println(Millisecond * n + Duration(5L) - Second / 2)
    println((Minute / n).toLong())

    val client = Client()
    client.timeout = Second * 2
    println(client.timeout)
    println(Signal(15).toInt())
}
