// P-570: the bounds of a library's declarations
package lib

import go.io.Reader
import go.io.Writer
import go.io.readAll

class Source<R : Reader>(val r: R) { fun text(): String = readAll(r).decodeToString() }
fun <T> pipe(t: T, s: String): Int where T : Reader, T : Writer { t.write(s.encodeToByteArray()); return t.read(ByteArray(8)) }
