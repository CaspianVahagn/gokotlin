package gokotlin.cli

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * The machine-wide slots of the warm compiler processes (P-188, ADR-0032 amendment): `slot-0.lock` .. `slot-<max-1>.lock` in a directory of the user (`~/.gokt/workers`, the
 * Gradle plugin passes it). A [WorkerMain] takes one before it says hello and holds it, an OS file lock (`FileChannel.tryLock`, `fcntl` on Linux and macOS), for as long as it
 * lives; the OS releases it when the process ends, after its idle time, a crash, a `kill -9`, or the end of its Gradle daemon (end of input). So the number of live warm
 * processes of all Gradle daemons of the user is at most `max`, by construction.
 *
 * The worker, not the Gradle daemon, holds the lock: a held slot is then a live worker and nothing else, and the daemon never opens a slot file. A POSIX lock belongs to the
 * process, and closing any channel of the file drops it, so a daemon with two class loaders of the plugin (a new plugin version in the same daemon) could release a slot
 * that another of its class loaders holds by probing it.
 */
internal object WorkerSlots {
    /** The slot this process holds: the channel stays open (and reachable, so no cleaner closes it) until the process ends. */
    @Volatile private var held: Pair<FileChannel, FileLock>? = null

    /** True when this process holds a slot. */
    val holding: Boolean get() = held?.second?.isValid == true

    /**
     * Takes the first free slot of [dir] below [max]; true when this process may serve (a slot is held, or [dir] cannot be used at all: then it runs without one, as
     * before P-188, and says why on [warn]); false when every slot is held by another process.
     */
    fun take(dir: Path, max: Int, warn: (String) -> Unit): Boolean {
        try {
            Files.createDirectories(dir)
            for (i in 0 until max.coerceAtLeast(1)) {
                val channel = FileChannel.open(dir.resolve("slot-$i.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
                val lock = try { channel.tryLock() } catch (e: IOException) { channel.close(); throw e }
                if (lock == null) { channel.close(); continue } // this process holds no lock on that file, so closing the channel releases nothing
                held = channel to lock
                // for a person who looks: which process holds the slot
                runCatching { channel.truncate(0); channel.write(ByteBuffer.wrap("${ProcessHandle.current().pid()}\n".toByteArray())) }
                return true
            }
            return false
        } catch (e: IOException) {
            warn("the slot directory $dir cannot be used (${e.message}); this process runs without a machine-wide slot")
            return true
        }
    }
}
