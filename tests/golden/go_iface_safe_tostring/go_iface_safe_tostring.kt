// P-447 (NG-009): `x?.toString()` of a Go interface with `String()` is that method, as `x.toString()` is; a named Go type and a Go struct too
import go.net.Conn
import go.net.Addr
import go.net.pipe
import go.time.Duration
import go.bytes.Buffer
fun remote(c: Conn): String = c.remoteAddr()?.toString() ?: ""
fun textLength(a: Addr?): Int = a?.toString()?.length ?: -1
fun d(x: Duration?): String? = x?.toString()
fun b(x: Buffer?): String = x?.toString() ?: "nob"
fun main() { val (a, _) = pipe(); println(remote(a!!)); println(textLength(null)); println(d(null)); println(b(null)) ; val x: Addr? = a.remoteAddr(); println(x?.toString()) ; println(x?.toString()?.length) }
