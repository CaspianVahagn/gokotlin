import go.io.fs.FileMode
import go.os.*

// P-181 (GK-045, ADR-0049): a file mode as Go writes it. `"600".toInt(8)` of two literals folds to the Go constant `0o600`, and a `FileMode`
// literal from 1 to 0o777 prints in octal whatever its Kotlin form; a string that is not a literal is parsed at run time (`strutil.AtoiRadix`).
val PRIVATE = FileMode("600".toInt(8))

fun parse(s: String, radix: Int): String =
    try {
        s.toInt(radix).toString()
    } catch (e: NumberFormatException) {
        "NumberFormatException"
    } catch (e: IllegalArgumentException) {
        "IllegalArgumentException"
    }

fun main() {
    val dir = mkdirTemp("", "gokt")
    val path = dir + "/secret.txt"
    // the umask decides what writeFile / mkdirAll create, so the modes are read after a chmod
    writeFile(path, "hi".encodeToByteArray(), FileMode("644".toInt(8)))
    chmod(path, PRIVATE)
    println(stat(path).mode().perm().toInt().toString(8))
    chmod(path, FileMode(0b110_100_000))
    println(stat(path).mode().perm().toInt().toString(8))
    chmod(path, FileMode(384))
    println(stat(path).mode().perm().toInt().toString(8))
    mkdirAll(dir + "/a/b", FileMode("0755".toInt(8)))
    chmod(dir + "/a/b", FileMode("0750".toInt(8)))
    println(stat(dir + "/a/b").mode().perm().toInt().toString(8))
    removeAll(dir)

    // the fold in the other bases Go can write, and as a plain Int
    val mask = "0777".toInt(8)
    println(mask)
    println("ff".toInt(16) + "101".toInt(2) + "0042".toInt(10))
    println("0".toInt(8))
    // not folded: a variable, a sign, a radix without a Go literal, a value above Int.MAX_VALUE, bad digits (thrown at run time, as on the JVM)
    val digits = "750"
    println(digits.toInt(8))
    println("-17".toInt(8))
    println("z".toInt(36))
    println("80000000".toInt(16))
    println(parse("9", 8))
    println(parse("1", 40))
}
