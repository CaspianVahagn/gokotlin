import go.os.getpid
import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** P-761: the lock of a project's `gen/` and the check that `gokt test` has tests to run. */
class ProjectLockTest : TempDirTest() {
    @Test
    fun `the lock is a file with the process number that the release removes`() {
        val root = tempDir()
        val lock = lockProject(root)
        val file = join(root, "build", "gokt.lock")
        assertEquals(getpid().toString(), readText(file))
        // a gokt that this one starts (go test) does not wait for itself
        lockProject(root).release()
        assertTrue(exists(file))
        lock.release()
        assertFalse(exists(file))
        assertFalse(exists(join(root, "build")), "the lock leaves no directory of its own")
    }

    @Test
    fun `a lock without a living owner is taken over`() {
        val root = tempDir()
        val file = join(root, "build", "gokt.lock")
        writeText(file, "999999999")
        val lock = lockProject(root)
        assertEquals(getpid().toString(), readText(file))
        lock.release()
    }

    @Test
    fun `test sources without a _test go file in gen are no test run`() {
        val root = tempDir()
        writeText(join(root, "gen", "cmd", "app", "Main.go"), "package main\n")
        val project = ResolvedProject(root, "example.com/app", GoktYaml(), emptyList(), listOf("MainTest.kt"), emptyList(), emptyList(), emptyList())
        assertTrue(missingTestFiles(project)!!.contains("1 test source file below src/test/kotlin, but gen/ holds no _test.go file"))
        writeText(join(root, "gen", "cmd", "app", "MainTest_test.go"), "package main\n")
        assertEquals(null, missingTestFiles(project))
    }
}
