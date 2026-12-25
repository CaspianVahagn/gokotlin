package app

import go.fmt.Stringer
import go.fmt.fprint
import go.fmt.sprint
import go.io.Reader
import go.io.readAll
import go.strings.Builder
import go.strings.newReader
import lib.By
import lib.Fixed
import lib.Log2
import lib.Logger
import lib.Named
import lib.Open
import lib.Out
import lib.Runes
import lib.Text
import lib.Twice

class Again(l: Logger) : Logger by l
class More(t: Twice) : Reader by t
class Sub(r: Reader) : Open(r) { var n = 0
    override fun read(p: ByteArray): Int { n++
        return super.read(p) } }
class Mine(b: By) : Named by b
class Plain : Stringer { override fun string(): String = "plain" }
class Loud(s: Stringer) : Text(s) { override fun string(): String = super.string() + "!" }
class Skip(r: go.io.RuneReader) : Runes(r) { override fun readRune(): Pair<Char, Int> { super.readRune()
    return super.readRune() } }

fun main() {
    println(readAll(Twice(newReader("one"))).decodeToString()); println(readAll(More(Twice(newReader("two")))).decodeToString())
    val b = Builder(); val a = Again(Out(b)); fprint(a, "three"); println("${b.string()} ${a.name()} ${a.write("4".encodeToByteArray())}")
    val s = Sub(newReader("four")); println(readAll(s).decodeToString() + s.n); println(readAll(Open(newReader("five"))).decodeToString())
    println(By(Fixed("six")).name() + Mine(By(Fixed("seven"))).name())
    val p = ByteArray(2); println("${Twice(newReader("abc")).read(p)} ${Open(newReader("a")).read(p)} ${Log2(a).write(p)} ${s.n}")
    println(sprint(Text(Plain())) + sprint(Loud(Plain())) + Loud(Plain()).string() + Text(Plain()).string())
    println("${Skip(newReader("xyz")).readRune()} ${Runes(newReader("xyz")).readRune()}")
}
