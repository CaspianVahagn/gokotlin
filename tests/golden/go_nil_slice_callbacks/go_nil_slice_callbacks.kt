// P-346 (Q799): a nil slice or map that Go hands to Kotlin other than as a call result, field or package variable read (P-340) is the empty value where its Kotlin
// type is non-null, also once Kotlin widens it to a nullable type:
// - a parameter of a method that implements a Go interface (`io.Writer.Write` with a nil `p`), of a lambda and of a function reference that Go calls: made non-nil
//   on entry (`if p == nil { p = []int8{} }`), only where the body may let it reach a nullable place;
// - a property of a class that Go fills (`json.Unmarshal` of `null` into `List<String>`, `Map<String, String>`, `ByteArray`): converted at the read, as P-340's reads;
// - the elements of a Go `[][]byte` result (`rt.Int8sList`), the components of a Go tuple (`bufio.ScanWords`), the value of an `fResult` twin (`filepath.Glob`),
//   the variables of a destructured Go call, a `MutableList` local that holds a Go slice field (`cmd.env`).
// The non-null negative cases (only `size`, printing, passing on to Go) stay the plain Go value.
import go.bufio.scanWords
import go.bufio.scanWordsResult
import go.bytes.trimSpace
import go.encoding.json.unmarshal
import go.io.Writer
import go.io.multiWriter
import go.os.exec.command
import go.path.filepath.glob
import go.path.filepath.globResult
import go.regexp.mustCompile
import go.slices.indexFunc
import go.syscall.parseDirent
import gokotlin.GoTags

fun isNull(x: Any?): Boolean = x == null

// a Go interface method: the parameter is stored in a nullable property
class Keep : Writer {
    var last: ByteArray? = null
    override fun write(p: ByteArray): Int {
        last = p
        return p.size
    }
}

// only its size: no entry check
class Count : Writer {
    var n = 0
    override fun write(p: ByteArray): Int {
        n += p.size
        return p.size
    }
}

@GoTags("json")
class Doc(
    var names: List<String> = listOf("x"),
    var tags: Map<String, String> = mapOf("k" to "v"),
    var raw: ByteArray = byteArrayOf(1),
    var rows: List<List<String>> = emptyList(),
    var count: List<String> = listOf("x"),
)

// a class that Go fills without tags: it is given to json.Unmarshal
class Plain(var Items: List<Int> = listOf(1))

var seenRow: List<String>? = listOf("unset")

fun keepRow(r: List<String>): Boolean {
    seenRow = r
    return true
}

fun main() {
    // a Go interface method that Go calls with a nil []byte (io.MultiWriter passes its argument on)
    val blank = trimSpace("  ".toByteArray())
    val k = Keep()
    multiWriter(k)!!.write(blank)
    println("interface method: null=${k.last == null} size=${k.last?.size}")
    val c = Count()
    multiWriter(c)!!.write(blank)
    println("interface method, size only: ${c.n}")

    // properties that json.Unmarshal sets to nil
    val d = Doc()
    unmarshal("""{"names": null, "tags": null, "raw": null, "rows": [null, ["x"]], "count": null}""".toByteArray(), d)
    val names: List<String>? = d.names
    val tags: Map<String, String>? = d.tags
    val raw: ByteArray? = d.raw
    println("json property: names=${names == null} tags=${tags == null} raw=${raw == null} any=${isNull(d.names)} size=${d.count.size} text=${d.count}")
    val p = Plain()
    unmarshal("""{"Items": null}""".toByteArray(), p)
    val items: List<Int>? = p.Items
    println("json property, untagged class: ${items == null}")

    // lambdas and a function reference that Go calls with the nil elements of a Go [][]string (decoded from JSON)
    var seen: List<String>? = listOf("unset")
    val i = indexFunc(d.rows) { r -> if (r.isEmpty()) { seen = r; true } else false }
    println("lambda: $i null=${seen == null}")
    val j = indexFunc(d.rows, ::keepRow)
    println("function reference: $j null=${seenRow == null}")
    var sizes = 0
    val none2 = indexFunc(d.rows) { r -> sizes += r.size; false }
    println("lambda, size only: $sizes $none2")

    // the elements of a Go [][]byte result: (a)|(b) on "b" has no match for group 1, a nil element
    val groups = mustCompile("(a)|(b)").findSubmatch("b".toByteArray())
    val g1: ByteArray? = groups[1]
    println("[][]byte element: null=${g1 == null} ${groups.map { it.size }}")

    // the components of a Go tuple: bufio.ScanWords of no data asks for more, (0, nil, nil)
    val words = scanWords(ByteArray(0), false)
    val token: ByteArray? = words.second
    println("tuple component: null=${token == null} ${words.first}")
    val (advance, tok) = scanWords(ByteArray(0), false)
    val tok2: ByteArray? = tok
    println("destructured: null=${tok2 == null} $advance")
    // syscall.ParseDirent hands back the `names` it is given: the nil of a Go read that was only passed on to Go
    val (consumed, count, newNames) = parseDirent(ByteArray(0), 0, glob("/gokotlin-p346-no-such-dir/*"))
    val widened: List<String>? = newNames
    println("destructured, no conversion: null=${widened == null} $consumed $count")
    val (_, _, sizeOnly) = parseDirent(ByteArray(0), 0, glob("/gokotlin-p346-no-such-dir/*"))
    println("destructured, size only: ${sizeOnly.size}")
    val dirent = parseDirent(ByteArray(0), 0, glob("/gokotlin-p346-no-such-dir/*"))
    println("tuple, no conversion: null=${isNull(dirent.third)} $dirent")
    val wordsResult = scanWordsResult(ByteArray(0), false).getOrThrow()
    val resultToken: ByteArray? = wordsResult.second
    println("tuple in a Result: null=${resultToken == null}")

    // the value of an fResult twin: Glob of a pattern without a match is (nil, nil)
    val none: List<String>? = globResult("/gokotlin-p346-no-such-dir/*").getOrNull()
    println("Result value: null=${none == null}")
    val plain = glob("/gokotlin-p346-no-such-dir/*")
    println("plain read, size only: ${plain.size}")

    // a MutableList local that holds a Go slice field (exec.Cmd.Env, nil by default)
    val cmd = command("true")
    val env = cmd.env
    val envList: List<String>? = env
    println("MutableList local: null=${envList == null} size=${env.size}")
}
