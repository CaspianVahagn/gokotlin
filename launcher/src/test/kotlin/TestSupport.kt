import go.os.getwd
import go.os.mkdirTemp
import go.path.filepath.join

/** A fresh empty temporary directory. */
fun tempDir(): String = mkdirTemp("", "gokt-launcher-test-")

/** The nearest file or directory [rel] in the working directory or above (go test runs in launcher/gen/cmd/gokt). */
fun findUp(rel: String): String {
    var d = getwd()
    while (true) {
        val candidate = join(d, rel)
        if (exists(candidate)) return candidate
        val up = parentOf(d)
        if (up == d) throw GoktException("$rel not found above ${getwd()}")
        d = up
    }
}

fun testSettings(home: String): Settings = Settings(home, true, null, null, null, null)
