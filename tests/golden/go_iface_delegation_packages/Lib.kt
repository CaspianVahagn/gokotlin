// P-584: a library whose classes delegate Go interfaces, read and extended by another package
package lib

import go.fmt.Stringer
import go.io.Reader
import go.io.RuneReader
import go.io.Writer
import gokotlin.GoName

class Twice(val r: Reader) : Reader by r
interface Logger : Writer { fun name(): String }
class Out(private val w: Writer) : Logger, Writer by w { override fun name(): String = "out" }
open class Open(r: Reader) : Reader by r
class Log2(l: Logger) : Logger by l
open class Text(s: Stringer) : Stringer by s
open class Runes(r: RuneReader) : RuneReader by r
interface Named { @GoName("Title") fun name(): String }
class Fixed(val n: String) : Named { override fun name(): String = n }
class By(n: Named) : Named by n
