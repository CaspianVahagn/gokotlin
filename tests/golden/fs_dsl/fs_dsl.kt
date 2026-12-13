import go.embed.FS as EmbedFS
import go.io.fs.FS
import go.io.fs.FileMode
import gokotlin.GoEmbed
import gokotlin.embedded
import go.os.dirFS
import go.os.readDir
import gokotlin.fs.*

// P-281: gokotlin.fs files and lifetimes. The case works in a temporary directory it makes itself and prints sizes and contents, never paths.
// U2: an embedded FS where an fs.FS is expected.
@GoEmbed("note.txt")
val embeddedFiles: EmbedFS = embedded()

fun lines(path: String): Int {
    var n = 0
    forEachLine(path) { n++ }
    return n
}

// Calls that end the function: the file and the temporary file are released by a `defer` of the function (P-248 tail shape).
fun printLines(path: String) {
    forEachLine(path) { println(it) }
}

fun storeConfig(path: String, text: String) {
    writeAtomic(path, FileMode("600".toInt(8))) { writeString(text) }
}

fun copyBoth(a: String, b: String) {
    copyFile(a, b)
}

// The block ends the function: `defer os.RemoveAll(dir)` (P-248 tail shape).
fun roundTrip(): String =
    withTempDir("fs-*") { dir ->
        writeText("$dir/a.txt", "one\ntwo\n")
        appendText("$dir/a.txt", "three\n")
        readText("$dir/a.txt")
    }

fun main() {
    print(embeddedFiles.readText("note.txt"))
    println(roundTrip())
    withTempDir { dir ->
        mkdirAll("$dir/x/y")
        println(exists("$dir/x/y"))
        println(exists("$dir/nope"))
        println(readTextOrNull("$dir/nope") == null)
        writeText("$dir/x/a.txt", "alpha\nbeta\ngamma\n")
        println(lines("$dir/x/a.txt"))
        copyFile("$dir/x/a.txt", "$dir/x/b.txt")
        println(readText("$dir/x/b.txt").length)
        copyTree("$dir/x", "$dir/z")
        println(readText("$dir/z/b.txt").length)
        val fsys: FS = dirFS(dir)!!
        println(fsys.readText("z/a.txt").length)
        writeAtomic("$dir/atomic.txt") { writeString("first") }
        writeAtomic("$dir/atomic.txt") { writeString("second") }
        println(readText("$dir/atomic.txt"))
        try {
            writeAtomic("$dir/atomic.txt") {
                writeString("lost")
                throw IllegalStateException("boom")
            }
        } catch (e: IllegalStateException) {
            println(e.message)
        }
        println(readText("$dir/atomic.txt"))
        storeConfig("$dir/config", "secret")
        println(readText("$dir/config"))
        copyBoth("$dir/config", "$dir/config2")
        printLines("$dir/x/a.txt")
        println(readDir(dir).size)
    }
}
