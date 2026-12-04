import go.os.ModePerm
import go.os.create
import go.os.mkdirAll
import go.os.readFile
import go.os.statResult
import go.encoding.hex.encodeToString
import go.path.filepath.abs
import go.path.filepath.dir
import go.path.filepath.join

/** Path of [parts] below each other with the separator of this OS. */
fun path(first: String, vararg more: String): String {
    var p = first
    for (m in more) p = join(p, m)
    return p
}

fun parentOf(path: String): String = dir(path)

fun ensureDir(path: String) {
    mkdirAll(path, ModePerm)
}

fun exists(path: String): Boolean = statResult(path).isSuccess

fun isDirectory(path: String): Boolean = statResult(path).getOrNull()?.isDir() ?: false

fun isFile(path: String): Boolean {
    val info = statResult(path).getOrNull() ?: return false
    return !info.isDir()
}

/** The names (not the paths) in [dir], sorted; empty when it does not exist. */
fun listNames(dir: String): List<String> {
    val entries = go.os.readDirResult(dir).getOrNull() ?: return emptyList()
    return entries.map { it!!.name() }
}

fun readText(path: String): String = readFile(path).toByteArray().decodeToString()

fun writeText(path: String, text: String) {
    ensureDir(parentOf(path))
    val f = create(path)!!
    try {
        f.write(text.encodeToByteArray().asList())
    } finally {
        f.close()
    }
}

/** The home directory of the user, or the current directory when it cannot be found. */
fun homeDir(): String = go.os.userHomeDirResult().getOrNull() ?: "."

fun absolute(path: String): String = abs(path)

fun hex(bytes: List<Byte>): String = encodeToString(bytes)
