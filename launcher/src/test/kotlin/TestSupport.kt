import go.os.chmod
import go.os.FileMode
import go.os.getwd
import go.os.mkdirTemp
import go.os.readDir
import go.os.removeAll
import go.path.filepath.join
import kotlin.test.AfterTest

/** The directories [tempDir] made that are not removed yet. The tests run one after the other, so this is the list of the running test. */
private val madeTempDirs = ArrayList<String>()

/** A fresh empty temporary directory. [TempDirTest] removes it after the test, so a test class that uses it (itself or through a helper) extends that. */
fun tempDir(): String {
    val dir = mkdirTemp("", "gokt-launcher-test-")
    madeTempDirs.add(dir)
    return dir
}

/**
 * P-791: removes the directories of [tempDir] after each test, one that failed included. scripts/check-launcher.sh fails when a `gokt-launcher-test-*` is left, which is a
 * class that uses [tempDir] without extending this.
 */
open class TempDirTest {
    @AfterTest
    fun removeTempDirs() {
        val dirs = madeTempDirs.toList()
        madeTempDirs.clear() // first: a directory that cannot be removed fails this test only
        for (dir in dirs) {
            if (isDirectory(dir)) makeWritable(dir) // a test may have removed its own
            removeAll(dir)
        }
    }
}

/** Gives the owner all rights on [dir] and the directories below it (a symbolic link is no directory here): nothing can be removed from a read-only one, as of a Go module cache. */
private fun makeWritable(dir: String) {
    chmod(dir, FileMode("700".toInt(8)))
    for (e in readDir(dir)) {
        if (e!!.isDir()) makeWritable(join(dir, e.name()))
    }
}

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
