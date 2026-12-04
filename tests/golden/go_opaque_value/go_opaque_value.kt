import go.os.*

// P-47: `time.Time` is held by value by APIs of a package that is bound (`os.FileInfo.ModTime`); the `time` package is bound transitively (P-19), so no `bind.extra` is needed
fun main() {
    val info = stat(".")!!
    val t = info.modTime()
    println(t.year() > 2000)
    println(info.isDir())
}
