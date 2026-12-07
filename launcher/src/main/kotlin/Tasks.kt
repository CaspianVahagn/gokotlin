import gokotlin.tui.Tui

/** One line of the palette and of `gokt tasks`: a command of this front end (`build`) or a Gradle task (`goktSync`), with the text that describes it. */
class Entry(val name: String, val group: String, val summary: String, val gradle: Boolean)

private const val COMMANDS_GROUP = "gokt commands"

/** The commands of [commands] and then the [tasks], in the order of the table and then by group (the plugin's `gokotlin` group first) and name. */
fun entriesOf(commands: List<Command>, tasks: List<GradleTask>): List<Entry> {
    val out = ArrayList<Entry>()
    for (c in commands) out.add(Entry(c.name, COMMANDS_GROUP, c.summary, false))
    val groups = orderedGroups(tasks.map { it.group }.distinct())
    for (g in groups) {
        for (t in tasks.filter { it.group == g }.sortedBy { it.name }) out.add(Entry(t.name, g, t.description, true))
    }
    return out
}

/** The plugin's `gokotlin` group first, the others by name, `other` last. */
private fun orderedGroups(groups: List<String>): List<String> { // Q468: no sortedWith
    val out = ArrayList<String>()
    if (groups.contains("gokotlin")) out.add("gokotlin")
    for (g in groups.sorted()) if (g != "gokotlin" && g != "other") out.add(g)
    if (groups.contains("other")) out.add("other")
    return out
}

/** `gokt tasks`: the commands and the Gradle tasks, grouped, one line per entry (the plain text that agents read). */
fun tasksText(entries: List<Entry>, source: String): String {
    val sb = StringBuilder()
    var width = 0 // Q468: no maxOfOrNull
    for (e in entries) if (e.name.length > width) width = e.name.length
    var group = ""
    for (e in entries) {
        if (e.group != group) {
            if (group.isNotEmpty()) sb.append('\n')
            group = e.group
            sb.append(if (e.gradle) "$group tasks (./gradlew, $source):" else "$group:").append('\n')
        }
        sb.append("  ").append(if (e.summary.isEmpty()) e.name else e.name.padEnd(width) + "  " + e.summary.lines().first()).append('\n')
    }
    return sb.toString()
}

/** `gokt tasks --json`: one JSON line, `[{"name":...,"kind":"command"|"gradle","group":...,"description":...}]`. */
fun tasksJson(entries: List<Entry>): String {
    val sb = StringBuilder()
    sb.append("[")
    var first = true
    for (e in entries) {
        if (!first) sb.append(',')
        first = false
        sb.append("{\"name\":").append(jsonString(e.name)).append(",\"kind\":").append(jsonString(if (e.gradle) "gradle" else "command"))
        sb.append(",\"group\":").append(jsonString(e.group)).append(",\"description\":").append(jsonString(e.summary)).append('}')
    }
    return sb.append(']').toString()
}

/** The longest name column of the palette: a longer name pushes its description further right. */
private const val NAME_COLUMN = 22

/** The longest description of a palette line; the full text is `gokt help <name>`. */
private const val SUMMARY_LENGTH = 46

/** The label of a palette line: the name padded to the widest one (at most [NAME_COLUMN]), then the first line of the summary, shortened. */
fun paletteLabel(e: Entry, width: Int): String {
    var first = (e.summary.lines().firstOrNull() ?: "").replace("\t", " ").trim()
    if (first.length > SUMMARY_LENGTH) first = first.substring(0, SUMMARY_LENGTH - 3).trimEnd() + "..."
    val column = if (width > NAME_COLUMN) NAME_COLUMN else width
    return if (first.isEmpty()) e.name else e.name.padEnd(column) + "  " + first
}

/** True for a command that cannot run without something typed after it (`export --out <dir>`, `init [dir]`, `run -- args`): the palette asks for the arguments. */
fun asksForArguments(c: Command): Boolean = c.positional || c.passthrough || c.synopsis.contains("<")

/** The text of `gokt help <name>` for a Gradle task: name, group, description and how it runs. */
fun taskHelp(t: GradleTask): String = buildString {
    appendLine("task ${t.name} (Gradle, group ${t.group})")
    if (t.description.isNotEmpty()) {
        appendLine()
        appendLine(t.description)
    }
    appendLine()
    appendLine("run:  gokt ${t.name}   or   ./gradlew ${t.name}")
}

/**
 * The palette (P-102c): a filterable select of every [Entry], the one the user takes is returned (null when there is nothing to choose from). The commands come first, then the
 * Gradle tasks with their group; the line shows the description. Cancelling (Ctrl+C) is the [gokotlin.tui.TuiException] of the form.
 */
fun pickEntry(tui: Tui, entries: List<Entry>): Entry? {
    if (entries.isEmpty()) return null
    val width = entries.maxOf { it.name.length }
    val picked = tui.form {
        group("gokt", "Type to filter, Enter runs the line, Ctrl+C leaves") {
            select<Entry>("Command or task") {
                filtering()
                for (e in entries) option(paletteLabel(e, width), e)
            }
        }
    }
    return picked.value
}
