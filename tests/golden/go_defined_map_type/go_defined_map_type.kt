import go.go.scanner.ErrorList
import go.go.token.Position
import go.io.fs.readFile
import go.net.url.Values
import go.testing.fstest.MapFS
import go.testing.fstest.MapFile

// P-316 (RW-01): a defined Go map type with methods (`type MapFS map[string]*MapFile`) is read, written and walked like a map, in place on the Go map:
// `x[k]` is Go's `x[k]` (null for a missing key), `x[k] = v`, `k in x`, `remove`, `size`, `keys`, `for ((k, v) in x)`; its methods and Go functions take it as it is.
// A defined slice type the same way by index (`go/scanner.ErrorList`).
fun file(text: String): MapFile {
    val f = MapFile()
    f.data = text.encodeToByteArray()
    return f
}

fun describe(fsys: MapFS): String {
    val names = ArrayList<String>()
    for ((name, f) in fsys) {
        names.add(name + ":" + f.data.size)
    }
    return names.sorted().joinToString(",")
}

fun main() {
    val fsys = MapFS()
    fsys["a.txt"] = file("alpha")
    fsys["b/c.txt"] = file("gamma")
    println(fsys.size)
    println("a.txt" in fsys)
    println(fsys.containsKey("x.txt"))
    println(fsys["a.txt"]?.data?.decodeToString())
    val missing = fsys["x.txt"]
    println(missing == null)

    // the methods of the Go type and a Go function that wants an fs.FS see what Kotlin wrote
    println(fsys.readFile("b/c.txt").decodeToString())
    println(readFile(fsys, "a.txt").decodeToString())

    // walked by Go's range; the order of a map is unspecified, so the program sorts
    println(describe(fsys))
    var total = 0
    for (name in fsys.keys) {
        total += name.length
    }
    println(total)
    println(fsys.keys.sorted())

    fsys.remove("a.txt")
    println(fsys.size)
    println(fsys.isEmpty())
    fsys.clear()
    println(fsys.isEmpty())

    // url.Values has Go's own Get and Set: those keep their names, the map operations that are free come in addition
    val q = Values()
    q.set("b", "2")
    q.add("a", "1")
    q.add("a", "3")
    println("" + q.size + " " + ("a" in q) + " " + q.get("a"))
    val pairs = ArrayList<String>()
    for ((k, vs) in q) {
        pairs.add(k + "=" + vs.joinToString("|"))
    }
    println(pairs.sorted())
    q.remove("b")
    println(q.encode())

    // a defined slice type: index, size and range
    val errs = ErrorList()
    val pos = Position()
    pos.line = 3
    errs.add(pos, "first")
    errs.add(pos, "second")
    println(errs.size)
    println(errs[1].msg)
    errs[0] = errs[1]
    for (e in errs) {
        println(e.msg)
    }
    println(errs.isEmpty())
}
