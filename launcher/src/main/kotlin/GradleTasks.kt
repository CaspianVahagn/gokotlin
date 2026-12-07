import go.os.environ
import go.os.exec.command
import go.os.getenv
import go.path.filepath.join

/** One task of the Gradle build of a project: its [name], the [group] it is listed under (`other` when it has none) and its [description]. */
class GradleTask(val name: String, val group: String, val description: String)

/** Where a task list came from, for the line that says so: the plugin task `goktTasks`, the text of `gradlew tasks --all` (an older plugin), the cache. */
class TaskList(val tasks: List<GradleTask>, val source: String)

/**
 * The tasks of the one-line JSON that the plugin task `goktTasks` prints (`[{"name":"goktBuild","group":"gokotlin","description":"..."}, ...]`, P-102c). The first line of
 * [text] that starts with `[` is taken; Gradle's own lines around it are ignored. Null when there is none.
 */
fun parseTaskJson(text: String): List<GradleTask>? {
    for (raw in text.lines()) {
        val line = raw.trim()
        if (!line.startsWith("[")) continue
        val tasks = ArrayList<GradleTask>()
        var i = 1
        while (i < line.length) {
            if (line[i] != '{') {
                i++
                continue
            }
            val members = HashMap<String, String>() // lookups only
            i++
            while (i < line.length && line[i] != '}') {
                if (line[i] != '"') {
                    i++
                    continue
                }
                val key = readJsonString(line, i)
                i = key.second
                while (i < line.length && line[i] != ':') i++
                i++
                while (i < line.length && line[i] != '"') i++
                val value = readJsonString(line, i)
                i = value.second
                members[key.first] = value.first
            }
            i++
            val name = members["name"] ?: continue
            tasks.add(GradleTask(name, members["group"] ?: "other", members["description"] ?: ""))
        }
        return tasks
    }
    return null
}

/** The JSON string that starts at the quote at [start]: its text and the index after the closing quote. */
private fun readJsonString(text: String, start: Int): Pair<String, Int> {
    val sb = StringBuilder()
    var i = start + 1
    while (i < text.length && text[i] != '"') {
        val c = text[i]
        if (c == '\\' && i + 1 < text.length) {
            val n = text[i + 1]
            if (n == 'n') sb.append('\n')
            else if (n == 't') sb.append('\t')
            else if (n == 'r') sb.append('\r')
            else if (n == 'u' && i + 5 < text.length) {
                sb.append(hexValue(text.substring(i + 2, i + 6)).toChar())
                i += 4
            } else sb.append(n)
            i += 2
        } else {
            sb.append(c)
            i++
        }
    }
    return Pair(sb.toString(), i + 1)
}

/** The number of four hex digits (`00e9`), 63 (`?`) when it is none. */
private fun hexValue(hex: String): Int { // Q468: no toIntOrNull(16)
    var n = 0
    for (c in hex) {
        val d = if (c in '0'..'9') c.code - 48 else if (c in 'a'..'f') c.code - 87 else if (c in 'A'..'F') c.code - 55 else return 63
        n = n * 16 + d
    }
    return n
}

/**
 * The tasks of the text of `./gradlew tasks --all --console=plain` (the fallback for a project whose plugin has no `goktTasks`): a heading `Gokotlin tasks` under a line of dashes
 * starts a group, `name - description` and `name` lines belong to it. Lines that are not a task (`To see all tasks...`, empty ones, the `Other tasks` of a build without a group) are skipped.
 */
fun parseTasksText(text: String): List<GradleTask> {
    val out = ArrayList<GradleTask>()
    val lines = text.lines()
    var group = "other"
    var i = 0
    while (i < lines.size) {
        val line = lines[i].trimEnd()
        val next = lines.getOrNull(i + 1)?.trim() ?: ""
        if (line.isNotEmpty() && next.length >= 3 && next.all { it == '-' } && !line.startsWith(" ")) {
            group = if (line.endsWith(" tasks")) line.removeSuffix(" tasks").lowercase() else line.lowercase()
            i += 2
            continue
        }
        if (line.isNotEmpty() && line[0] != ' ' && line[0] != '-' && !line.contains(" ") || (line.contains(" - ") && line[0] != ' ')) {
            val name = line.substringBefore(" - ").trim()
            val description = if (line.contains(" - ")) line.substringAfter(" - ").trim() else ""
            if (name.isNotEmpty() && !name.contains(" ") && !name.endsWith(":")) out.add(GradleTask(name, group, description))
        }
        i++
    }
    return out
}

/** `name  size  mtime` of the build files, one per line: the cache of the task list is valid while this text is the same. */
fun taskFingerprint(root: String): String {
    val sb = StringBuilder()
    sb.append(GOKT_VERSION).append('\n')
    for (rel in listOf("build.gradle.kts", "build.gradle", "settings.gradle.kts", "settings.gradle", "gradle.properties", "gradle/wrapper/gradle-wrapper.properties", "gokt.yaml", "go.mod")) {
        val info = go.os.statResult(join(root, rel)).getOrNull() ?: continue
        sb.append(rel).append(' ').append(info.size().toString()).append(' ').append(info.modTime().unixNano().toString()).append('\n')
    }
    return sb.toString()
}

private fun cacheFile(root: String): String = join(root, "build", "gokt", "tasks.json")

/** The cached task list when it was written for the current [taskFingerprint]; null otherwise. The file is the fingerprint, a line `---`, then the JSON. */
fun readTaskCache(root: String): List<GradleTask>? {
    val file = cacheFile(root)
    if (!isFile(file)) return null
    val text = readText(file)
    val at = text.indexOf("---\n")
    if (at < 0 || text.substring(0, at) != taskFingerprint(root)) return null
    return parseTaskJson(text.substring(at + 4))
}

/** Stores [tasks] for the build files of [root] (below `build/gokt`, which `gokt clean` removes). */
fun writeTaskCache(root: String, tasks: List<GradleTask>) {
    writeText(cacheFile(root), taskFingerprint(root) + "---\n" + taskJson(tasks) + "\n")
}

/** [tasks] as the JSON line of `goktTasks`. */
fun taskJson(tasks: List<GradleTask>): String {
    val sb = StringBuilder() // Q468: no StringBuilder(String)
    sb.append("[")
    var first = true
    for (t in tasks) {
        if (!first) sb.append(',')
        first = false
        sb.append("{\"name\":").append(jsonString(t.name)).append(",\"group\":").append(jsonString(t.group)).append(",\"description\":").append(jsonString(t.description)).append('}')
    }
    return sb.append(']').toString()
}

private fun hexDigit(n: Int): Char = if (n < 10) (48 + n).toChar() else (87 + n).toChar()

/** [text] as a JSON string. */
fun jsonString(text: String): String {
    val sb = StringBuilder()
    sb.append("\"")
    for (c in text) {
        if (c == '"') sb.append("\\\"")
        else if (c == '\\') sb.append("\\\\")
        else if (c == '\n') sb.append("\\n")
        else if (c == '\r') sb.append("\\r")
        else if (c == '\t') sb.append("\\t")
        else if (c < ' ') sb.append("\\u00").append(hexDigit(c.code / 16)).append(hexDigit(c.code % 16))
        else sb.append(c)
    }
    return sb.append('"').toString()
}

/** The tasks of the cache of [root] (see [readTaskCache]), or null: a missing wrapper means there is nothing to read, an empty list. */
fun cachedTasks(root: String): TaskList? {
    if (!isFile(join(root, "gradlew"))) return TaskList(emptyList(), "no Gradle wrapper")
    val cached = readTaskCache(root) ?: return null
    return TaskList(cached, "cache")
}

/**
 * Asks Gradle for the tasks of the build at [root] (P-102c, ADR-0040 amendment) and stores the answer in the cache. [gradle] runs `./gradlew <args>` there and returns its standard
 * output, or null when it failed. The plugin task `goktTasks` is asked first (it lists the tasks the build script registered, with group and description); a build whose plugin does not
 * have it is read from the text of `tasks --all`.
 */
fun fetchTasks(root: String, gradle: (List<String>) -> String?): TaskList {
    val json = gradle(listOf("-q", "--console=plain", "goktTasks"))
    val fromPlugin = if (json == null) null else parseTaskJson(json)
    var result = if (fromPlugin != null) TaskList(fromPlugin, "goktTasks") else null
    if (result == null) {
        val text = gradle(listOf("-q", "--console=plain", "tasks", "--all"))
        result = if (text == null) TaskList(emptyList(), "gradlew failed") else TaskList(parseTasksText(text), "gradlew tasks --all")
    }
    if (result.tasks.isNotEmpty()) writeTaskCache(root, result.tasks)
    return result
}

/** The standard output of [name] with [args] in [dir] with [extraEnv] added, or null when it cannot be started or exits with an error. */
fun captureIn(dir: String, extraEnv: List<String>, name: String, args: List<String>): String? {
    val cmd = command(name, *args.toTypedArray())!!
    cmd.dir = dir
    cmd.env = (environ() + extraEnv).toMutableList()
    val out = cmd.outputResult().getOrNull() ?: return null
    return out.toByteArray().decodeToString()
}

/** The environment that points `./gradlew` at the JDK 25 gokt found, unless `JAVA_HOME` is set. */
fun gradleEnvironment(jdkHome: String?): List<String> = if (jdkHome == null || getenv("JAVA_HOME").isNotEmpty()) emptyList() else listOf("JAVA_HOME=$jdkHome")
