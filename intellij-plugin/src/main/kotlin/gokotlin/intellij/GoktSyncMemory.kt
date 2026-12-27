package gokotlin.intellij

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/** P-464: how much of the machine a `goktSync` may use. The decisions are free of the IDE (GoktSyncMemoryTest). */
object GoktSyncMemory {
    private const val GB = 1024L * 1024 * 1024

    /** Below this much available memory no Gradle run starts: a Gradle daemon and the compiler daemon together need about this much. */
    const val MIN_AVAILABLE = 3 * GB

    /** What stays free for the IDE and the rest when the workers are counted, and what one worker (a `gokt bind` with its `go list`, a `go build`) may take. */
    private const val RESERVE = 3 * GB
    private const val PER_WORKER = 2 * GB
    private const val MAX_WORKERS = 4

    /**
     * Gradle's `--max-workers` for a run with [available] bytes of memory, or null: too little memory, do not start. An unknown amount (null) is
     * two workers. Gradle's own default is one worker per core, whatever the memory.
     */
    fun workers(available: Long?, cores: Int): Int? = when {
        available == null -> minOf(2, maxOf(1, cores))
        available < MIN_AVAILABLE -> null
        else -> ((available - RESERVE) / PER_WORKER).coerceIn(1, minOf(MAX_WORKERS, maxOf(1, cores)).toLong()).toInt()
    }

    /** `MemAvailable` of the text of `/proc/meminfo` in bytes: free memory plus the caches that the kernel can drop. */
    fun parseMemAvailable(meminfo: String): Long? =
        meminfo.lineSequence().firstOrNull { it.startsWith("MemAvailable:") }?.split(' ')?.firstNotNullOfOrNull { it.toLongOrNull() }?.times(1024)

    /** The memory that new processes can take now, or null where the system does not say it (macOS reports free memory without its caches, nearly 0). */
    fun available(): Long? = runCatching {
        val meminfo = Path.of("/proc/meminfo")
        when {
            Files.isReadable(meminfo) -> parseMemAvailable(Files.readString(meminfo))
            System.getProperty("os.name").startsWith("Windows") -> (ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).freeMemorySize
            else -> null
        }
    }.getOrNull()

    /** What [workersNow] asks; a test replaces it. */
    @Volatile internal var availableNow: () -> Long? = ::available

    private val told = ConcurrentHashMap.newKeySet<String>()

    /** The workers for a run that starts now; null (and one balloon with [title] and [advice], HTML, until memory is back) when the memory is too low. */
    fun workersNow(
        project: Project, base: String, title: String = "gokotlin: goktSync skipped",
        advice: String = "The Go stubs may be out of date: close something and sync Gradle again, or run ./gradlew goktSync.",
    ): Int? {
        val available = availableNow()
        val workers = workers(available, Runtime.getRuntime().availableProcessors())
        if (workers != null) { told.remove(base); return workers }
        if (told.add(base)) NotificationGroupManager.getInstance().getNotificationGroup("gokotlin").createNotification(
            title,
            "Only ${"%.1f".format((available ?: 0).toDouble() / GB)} GB of memory is available. $advice",
            NotificationType.WARNING,
        ).notify(project)
        return null
    }
}
