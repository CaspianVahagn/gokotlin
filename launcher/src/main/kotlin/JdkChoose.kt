import gokotlin.tui.Tui
import gokotlin.tui.UiKind

/** What the user picked in the JDK select: one of the found JDKs, the download, or a path to type. */
class JdkPick(val kind: Int, val jdk: JdkInfo?)

private const val PICK_FOUND = 0
private const val PICK_DOWNLOAD = 1
private const val PICK_PATH = 2

/** True when a person can answer: a prompt is shown (or asked as lines on `--plain` at a terminal) and `--yes` is not given. */
fun canAsk(tui: Tui): Boolean = !tui.ui.yes && (tui.ui.kind != UiKind.PLAIN || tui.ui.linePrompts)

/** `~/...` for a path below [userHome]. */
fun tildePath(path: String, userHome: String): String =
    if (userHome.isNotEmpty() && userHome != "." && path.startsWith(userHome + "/")) "~" + path.substring(userHome.length) else path

private fun jdkLabel(j: JdkInfo, userHome: String): String {
    val vendor = if (j.vendor.isEmpty()) "" else " " + j.vendor
    return "JDK ${j.version}$vendor, ${tildePath(j.home, userHome)} (${j.source})"
}

/** The note above the select: the JDKs that are not offered because they are too old, with the reason. */
private fun notOffered(candidates: List<JdkInfo>, userHome: String): String {
    val lines = ArrayList<String>()
    val old = candidates.filter { !usable(it) }
    for (j in old.take(6)) lines.add("JDK ${j.version} at ${tildePath(j.home, userHome)} (${j.source}): too old, gokotlin needs JDK $REQUIRED_JAVA or newer")
    if (old.size > 6) lines.add("... and ${old.size - 6} more that are too old")
    return lines.joinToString("\n")
}

private fun installHints(): String =
    "To install one yourself: `sdk install java 25-tem` (SDKMAN), `mise use -g java@temurin-25` (mise), `asdf install java temurin-25.0.1+9` (asdf)."

/** Asks for the path of a JDK until it is one (version 25 or newer). */
private fun askPath(tui: Tui): JdkInfo {
    val text = tui.input("Path to a JDK $REQUIRED_JAVA") {
        placeholder = "/path/to/jdk-25"
        validate {
            val j = readJdk(it.trim(), "entered")
            if (j == null) "no JDK there: expected bin/java and a release file"
            else if (!usable(j)) "that is JDK ${j.major}: gokotlin needs JDK $REQUIRED_JAVA or newer"
            else null
        }
    }
    return readJdk(text.trim(), "entered") ?: throw GoktException("$text is no JDK $REQUIRED_JAVA")
}

/**
 * The JDK choice (P-102b): the JDKs of [candidates] that are version 25 or newer first, the older ones named in a note with the reason, "Download Temurin 25" (unless
 * downloads are off) and "Enter a path". The answer is stored in `~/.gokt/config` and reused; a download runs after a confirmation. Null when [tui] cannot ask.
 */
fun chooseJdk(s: Settings, tui: Tui, candidates: List<JdkInfo>): JdkChoice? {
    if (!canAsk(tui)) return null
    val userHome = homeDir()
    val offered = candidates.filter { usable(it) }
    while (true) {
        val answer = tui.form {
            group("JDK", "gokt needs a JDK $REQUIRED_JAVA to run the compiler") {
                val extra = notOffered(candidates, userHome)
                if (extra.isNotEmpty()) note("Found, not offered", extra)
                if (offered.isEmpty()) note("No JDK $REQUIRED_JAVA found", installHints())
                select<JdkPick>("Which JDK should gokt use?") {
                    for (j in offered) option(jdkLabel(j, userHome), JdkPick(PICK_FOUND, j))
                    if (!s.noDownload) option("Download Temurin $REQUIRED_JAVA into ${tildePath(s.home, userHome)} (about 190 MB)", JdkPick(PICK_DOWNLOAD, null), default = offered.isEmpty())
                    option("Enter a path", JdkPick(PICK_PATH, null), default = offered.isEmpty() && s.noDownload)
                }
            }
        }
        val pick = answer.value
        if (pick.kind == PICK_FOUND) {
            val j = pick.jdk!!
            storeJdk(s, j.home)
            note("using JDK ${j.major} at ${j.home} (chosen, stored in ${configFile(s.home)})")
            return JdkChoice(j.home, "chosen, stored in ${configFile(s.home)}", j.major)
        }
        if (pick.kind == PICK_PATH) {
            val j = askPath(tui)
            storeJdk(s, j.home)
            note("using JDK ${j.major} at ${j.home} (chosen, stored in ${configFile(s.home)})")
            return JdkChoice(j.home, "chosen, stored in ${configFile(s.home)}", j.major)
        }
        if (tui.confirm("Download Temurin $REQUIRED_JAVA (about 190 MB) into ${tildePath(s.home, userHome)}?", true)) {
            val d = downloadJdk(s)
            storeJdk(s, d.home)
            return d
        }
    }
}

/** Remembers [home] as the JDK of this user. */
fun storeJdk(s: Settings, home: String) {
    setConfigValue(s.home, "jdk", home)
}

/** One line per JDK found for `gokt jdk` and `gokt doctor`: the one in use is marked. */
fun jdkLines(candidates: List<JdkInfo>, used: String?, userHome: String): List<String> {
    val lines = ArrayList<String>()
    for (j in candidates) {
        val mark = if (used == j.home) "*" else " " // Q467: the nullable operand first
        val note = if (usable(j)) "" else " - too old, needs JDK $REQUIRED_JAVA"
        lines.add("$mark ${jdkLabel(j, userHome)}$note")
    }
    return lines
}

/** `gokt jdk`: show the JDK in use and the ones found; `--choose` asks, `--set <path>` stores a path, `--unset` forgets the stored choice. */
fun jdkCommand(s: Settings, tui: Tui, env: JdkEnv, flags: Map<String, String>): Int {
    if (flags.containsKey("--set")) {
        val path = flags["--set"]!!
        val j = readJdk(path, "entered") ?: throw GoktException("$path is no JDK: expected bin/java and a release file")
        if (!usable(j)) throw GoktException("$path is JDK ${j.major}: gokotlin needs JDK $REQUIRED_JAVA or newer")
        storeJdk(s, j.home)
        println("gokt: JDK ${j.major} at ${j.home} stored in ${configFile(s.home)}")
        return 0
    }
    if (flags.containsKey("--unset")) {
        setConfigValue(s.home, "jdk", null)
        println("gokt: the stored JDK is forgotten (${configFile(s.home)})")
        return 0
    }
    val r = resolveJdk(s, env)
    if (flags.containsKey("--choose")) {
        if (!canAsk(tui)) throw GoktException("gokt jdk --choose needs a terminal: use gokt jdk --set <path>")
        val picked = chooseJdk(s, tui, r.candidates) ?: throw GoktException("no JDK was chosen")
        println("gokt: JDK ${picked.major} at ${picked.home} (${picked.source})")
        return 0
    }
    val c = r.choice
    if (c == null) println("gokt: no JDK $REQUIRED_JAVA found: the first build downloads Temurin $REQUIRED_JAVA into ${s.home} (gokt jdk --choose picks another)")
    else println("gokt: JDK ${c.major} at ${c.home} (${c.source})")
    val userHome = env.userHome
    for (line in jdkLines(r.candidates, c?.home, userHome)) println("  $line")
    return 0
}
