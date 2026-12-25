// P-570: a Go type that is no interface has no Go constraint
import go.bytes.Buffer
import go.bytes.newBufferString
import go.time.Duration
import go.time.Second

fun <T : Buffer> size(t: T): Int = t.len()
fun <T : Duration> text(t: T): String = t.string()
class Box<T : Buffer>(val t: T)

fun main() { println(size(newBufferString("abc"))); println(text(Second)); println(Box(newBufferString("a")).t.len()) }
