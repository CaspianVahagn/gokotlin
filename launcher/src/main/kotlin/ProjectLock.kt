import go.os.chtimes
import go.os.findProcessResult
import go.os.getenv
import go.os.getpid
import go.os.link
import go.os.openFile
import go.os.rename
import go.os.setenv
import go.os.statResult
import go.os.unsetenv
import go.os.FileMode
import go.os.O_CREATE
import go.os.O_EXCL
import go.os.O_WRONLY
import go.path.filepath.join
import go.syscall.Signal
import go.time.Millisecond
import go.time.Second
import go.time.after
import go.time.now
import go.time.since
import go.time.sleep

// P-761: `gen/` and build/gokt are one per project, and a build with the tests leaves other files there than one without: a `gokt run` beside a `gokt test` removed the
// `_test.go` files that `go test` was about to read. The commands that write them take the project's lock, a file that only one process can create (no flock: not on Windows).

/** Names the project whose lock a parent `gokt` holds: a `gokt` that its `go test` starts in the same project does not wait for it. */
private const val LOCK_ENV = "GOKT_PROJECT_LOCK"

/** The holder touches its lock every second; one that is older than this was left behind, also when its process number is in use again. */
private val LOCK_STALE = Second * 15

/** `os.ErrProcessDone`, which a signal to a process that has ended gives. */
private const val PROCESS_DONE = "os: process already finished"

class ProjectLock(private val file: String?, private val done: Chan<Boolean>, private val madeDirectory: Boolean = false) {
    private var held = file != null

    /** Gives the lock up; a second call does nothing. */
    fun release() {
        if (!held) return
        held = false
        done.close()
        unsetenv(LOCK_ENV)
        if (lockOwner(file!!) == getpid().toString()) go.os.removeResult(file)
        if (madeDirectory) go.os.removeResult(parentOf(file)) // stays when something was built into it
    }
}

/** The lock of the project [root], `build/gokt.lock`; waits while another `gokt` holds it and says so once. A process that ended without releasing it is noticed. */
fun lockProject(root: String): ProjectLock {
    val done = Chan<Boolean>()
    if (getenv(LOCK_ENV) == root) return ProjectLock(null, done)
    val file = join(root, "build", "gokt.lock")
    var madeDirectory = false
    var told = false
    var failures = 0
    while (true) {
        // inside the loop: the holder of before removes a build/ that it created and left empty
        if (!isDirectory(parentOf(file))) {
            ensureDir(parentOf(file))
            madeDirectory = true
        }
        try {
            val f = openFile(file, O_WRONLY or O_CREATE or O_EXCL, FileMode("644".toInt(8)))
            f.write(getpid().toString().encodeToByteArray())
            f.close()
            break
        } catch (e: GoError) {
            if (!exists(file)) {
                // removed between the two calls, or the directory cannot be written
                if (++failures > 20) throw GoktException("cannot create $file: ${e.message}")
                sleep(Millisecond * 50)
                continue
            }
        }
        val owner = lockOwner(file)
        if (abandoned(file, owner)) {
            removeAbandoned(file, owner)
            continue
        }
        if (!told) {
            note("another gokt command is working in $root${if (owner.isEmpty()) "" else " (process $owner)"}; waiting for it")
            told = true
        }
        sleep(Millisecond * 100)
    }
    go {
        while (true) {
            var ended = false
            select {
                onReceive(done) { _ -> ended = true }
                onReceive(after(Second)) { _ -> }
            }
            if (ended) break
            val t = now()
            try {
                chtimes(file, t, t)
            } catch (e: GoError) {
                // the next round, or nobody: a lock that cannot be touched is taken over after a while
            }
        }
    }
    setenv(LOCK_ENV, root)
    return ProjectLock(file, done, madeDirectory)
}

/** The process number in the lock [file]; empty when it is gone or not written yet. */
private fun lockOwner(file: String): String = try {
    readText(file)
} catch (e: GoError) {
    ""
}

private fun abandoned(file: String, owner: String): Boolean {
    val info = statResult(file).getOrNull() ?: return false
    if (since(info.modTime()) > LOCK_STALE) return true
    val pid = owner.toIntOrNull() ?: return false
    // Windows fails here for a process that is gone; Unix says so only when it is signalled (signal 0 sends nothing)
    val process = findProcessResult(pid).getOrNull() ?: return true
    val answer = process.signalResult(Signal(0)).exceptionOrNull() as? GoError
    return answer != null && answer.message == PROCESS_DONE
}

/** Takes the lock [file] of [owner] away. Two that find it at once: only the one whose rename got that lock removes it, the other puts the newer one back. */
private fun removeAbandoned(file: String, owner: String) {
    val aside = "$file.${getpid()}"
    try {
        rename(file, aside)
    } catch (e: GoError) {
        return
    }
    if (lockOwner(aside) != owner) {
        try {
            link(aside, file)
        } catch (e: GoError) {
            // a third one has locked in between
        }
    }
    go.os.removeResult(aside)
}
