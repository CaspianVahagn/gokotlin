import go.path.filepath.dir
import go.path.filepath.evalSymlinksResult
import go.path.filepath.join

/** A JDK on this machine: where it is, what its `release` file says (no process is started) and which source reported it. */
class JdkInfo(val home: String, val vendor: String, val version: String, val major: Int, val source: String)

/**
 * What the discovery looks at, so that a test can give it fake directory trees and a fake `mise` / `java_home`: [userHome], the environment [vars], the OS name
 * [goos], a [root] that is put before the system locations (`/usr/lib/jvm`, `/Library/Java/JavaVirtualMachines`, ...; empty on a real machine), the working
 * directory [cwd] (project pins are looked up from there) and [run], which starts an optional command and returns its output, null when it is missing or fails.
 */
class JdkEnv(
    val userHome: String,
    val vars: Map<String, String>,
    val goos: String,
    val root: String,
    val cwd: String,
    val run: (String, List<String>) -> String?,
) {
    fun v(name: String): String = vars[name] ?: ""

    /** [p] below the fake root, or [p] itself. */
    fun sys(p: String): String = if (root.isEmpty()) p else join(root, p)

    companion object {
        /** The environment of this process. */
        fun process(cwd: String): JdkEnv =
            JdkEnv(homeDir(), gokotlin.tui.processEnv(), go.runtime.GOOS, "", cwd) { name, args -> captureAll(name, args) }
    }
}

/** The output of a command (standard output and standard error: `java_home -V` writes to stderr), or null when it cannot be run or fails. */
fun captureAll(name: String, args: List<String>): String? {
    if (go.os.exec.lookPathResult(name).isFailure) return null
    val cmd = go.os.exec.command(name, *args.toTypedArray())!!
    val out = cmd.combinedOutputResult().getOrNull() ?: return null
    return out.toByteArray().decodeToString().trim()
}

/** The major version of a `JAVA_VERSION` text: `25.0.1` is 25, `26-ea` is 26, the old `1.8.0_292` is 8; 0 when it cannot be read. */
fun parseMajor(version: String): Int {
    val parts = version.split(".")
    val first = parts[0].substringBefore("-").substringBefore("+").substringBefore("_")
    val n = first.toIntOrNull() ?: return 0
    if (n == 1 && parts.size > 1) return parts[1].substringBefore("-").substringBefore("+").substringBefore("_").toIntOrNull() ?: 1
    return n
}

/** The numbers of a version text in order (`25.0.1+9` is 25, 0, 1, 9), for ordering. */
private fun versionParts(version: String): List<Int> {
    val parts = ArrayList<Int>()
    var cur = ""
    for (ch in version) {
        if (ch in '0'..'9') {
            cur += ch
        } else {
            if (cur.isNotEmpty()) parts.add(cur.toIntOrNull() ?: 0)
            cur = ""
        }
    }
    if (cur.isNotEmpty()) parts.add(cur.toIntOrNull() ?: 0)
    return parts
}

/** True when version text [a] is newer than [b]. */
fun newerVersion(a: String, b: String): Boolean {
    val x = versionParts(a)
    val y = versionParts(b)
    var i = 0
    while (i < x.size || i < y.size) {
        val p = if (i < x.size) x[i] else 0
        val q = if (i < y.size) y[i] else 0
        if (p != q) return p > q
        i++
    }
    return false
}

private fun unquote(s: String): String = s.trim().removePrefix("\"").removeSuffix("\"")

/** The JDK at [dir] (a JDK home, or a macOS bundle with `Contents/Home`), read from `bin/java` and the `release` file; null when it is none. */
fun readJdk(dir: String, source: String): JdkInfo? {
    val home = jdkHomeIn(dir)
    if (!isFile(join(home, "bin", javaExecutable()))) return null
    val release = join(home, "release")
    if (!isFile(release)) return null
    var version = ""
    var vendor = ""
    for (line in readText(release).lines()) {
        if (line.startsWith("JAVA_VERSION=")) version = unquote(line.removePrefix("JAVA_VERSION="))
        else if (line.startsWith("IMPLEMENTOR=")) vendor = unquote(line.removePrefix("IMPLEMENTOR="))
    }
    val major = parseMajor(version)
    if (major == 0) return null
    return JdkInfo(home, vendor, version, major, source)
}

/** The JDKs in the directories below [parent] whose names [accept]s, newest first. */
private fun jdksBelow(parent: String, source: String, accept: (String) -> Boolean): List<JdkInfo> {
    val found = ArrayList<JdkInfo>()
    for (name in listNames(parent)) {
        if (!accept(name)) continue
        val jdk = readJdk(join(parent, name), source) ?: continue
        found.add(jdk) // Q467: no add(index, element), insert by swapping
        var at = found.size - 1
        while (at > 0 && newerVersion(found[at].version, found[at - 1].version)) {
            val above = found[at - 1]
            found[at - 1] = found[at]
            found[at] = above
            at--
        }
    }
    return found
}

private fun everyName(name: String): Boolean = true

private fun dataHome(env: JdkEnv): String {
    val xdg = env.v("XDG_DATA_HOME")
    return if (xdg.isNotEmpty()) xdg else join(env.userHome, ".local", "share")
}

private fun sdkmanDir(env: JdkEnv): String {
    val d = env.v("SDKMAN_DIR")
    return join(if (d.isNotEmpty()) d else join(env.userHome, ".sdkman"), "candidates", "java")
}

private fun miseDir(env: JdkEnv): String {
    val d = env.v("MISE_DATA_DIR")
    return join(if (d.isNotEmpty()) d else join(dataHome(env), "mise"), "installs", "java")
}

private fun asdfDir(env: JdkEnv): String {
    val d = env.v("ASDF_DATA_DIR")
    return join(if (d.isNotEmpty()) d else join(env.userHome, ".asdf"), "installs", "java")
}

private fun gradleDir(env: JdkEnv): String {
    val d = env.v("GRADLE_USER_HOME")
    return join(if (d.isNotEmpty()) d else join(env.userHome, ".gradle"), "jdks")
}

/** The JDK that `java` on PATH starts, when `bin/java` is below a JDK home. */
private fun javaOnPath(env: JdkEnv): JdkInfo? {
    for (d in env.v("PATH").split(pathListSeparator())) {
        if (d.isEmpty()) continue
        val exe = join(d, javaExecutable())
        if (!isFile(exe)) continue
        val real = evalSymlinksResult(exe).getOrNull() ?: exe
        return readJdk(dir(dir(real)), "java on PATH")
    }
    return null
}

/** The JDKs of the macOS `java_home -V` listing: the path is the last field of every line. */
private fun javaHomeListing(env: JdkEnv): List<String> {
    val out = env.run("/usr/libexec/java_home", listOf("-V")) ?: return emptyList()
    val paths = ArrayList<String>()
    for (line in out.lines()) {
        val p = line.substringAfterLast("\" ").trim()
        if (p.startsWith("/") && !p.contains(" - ")) paths.add(p)
    }
    return paths
}

private fun windowsJdks(env: JdkEnv): List<JdkInfo> {
    val found = ArrayList<JdkInfo>()
    val programFiles = ArrayList<String>()
    for (name in listOf("ProgramFiles", "ProgramW6432")) {
        val d = env.v(name)
        if (d.isNotEmpty() && d !in programFiles) programFiles.add(d)
    }
    for (pf in programFiles) {
        for (vendor in listOf("Eclipse Adoptium", "Java", "Microsoft", "Zulu")) {
            found.addAll(jdksBelow(join(pf, vendor), "system ($vendor)", ::everyName))
        }
    }
    return found
}

private fun systemJdks(env: JdkEnv): List<JdkInfo> {
    val found = ArrayList<JdkInfo>()
    if (env.goos == "windows") return windowsJdks(env)
    if (env.goos == "darwin") {
        found.addAll(jdksBelow(env.sys("/Library/Java/JavaVirtualMachines"), "system", ::everyName))
        for (p in javaHomeListing(env)) readJdk(p, "java_home")?.let { found.add(it) }
        for (prefix in listOf("/opt/homebrew", "/usr/local")) {
            val opt = env.sys(join(prefix, "opt"))
            for (name in listNames(opt)) {
                if (!name.startsWith("openjdk")) continue
                val base = join(opt, name, "libexec")
                val jdk = readJdk(join(base, "openjdk.jdk"), "Homebrew") ?: readJdk(base, "Homebrew") ?: continue
                found.add(jdk)
            }
        }
        found.addAll(jdksBelow(join(env.userHome, "Library", "Java", "JavaVirtualMachines"), "system", ::everyName))
        return found
    }
    found.addAll(jdksBelow(env.sys("/usr/lib/jvm"), "system", ::everyName))
    found.addAll(jdksBelow(env.sys("/usr/lib64/jvm"), "system", ::everyName))
    found.addAll(jdksBelow(env.sys("/usr/java"), "system", ::everyName))
    found.addAll(jdksBelow(env.sys("/opt"), "system") { it.lowercase().contains("jdk") || it.lowercase().contains("java") })
    val brew = env.sys("/home/linuxbrew/.linuxbrew/opt")
    for (name in listNames(brew)) {
        if (name.startsWith("openjdk")) readJdk(join(brew, name, "libexec"), "Homebrew")?.let { found.add(it) }
    }
    return found
}

/**
 * Every JDK that the sources below report, in the documented order: GOKT_JAVA_HOME, JAVA_HOME, `java` on PATH, the JDK this launcher downloaded, SDKMAN, mise
 * (`mise where java`, then its install directory), asdf, jenv, IntelliJ (`~/.jdks`), Gradle toolchains, the system locations. A JDK that two sources report
 * (a symlink, `current`) is listed once, under the first source. Every JDK is in the list whatever its version: [usable] tells the ones of version 25 or newer.
 */
fun discoverJdks(s: Settings, env: JdkEnv): List<JdkInfo> {
    val all = ArrayList<JdkInfo>()
    val gh = s.javaHome
    if (gh != null) readJdk(gh, "GOKT_JAVA_HOME")?.let { all.add(it) }
    val jh = env.v("JAVA_HOME")
    if (jh.isNotEmpty()) readJdk(jh, "JAVA_HOME")?.let { all.add(it) }
    javaOnPath(env)?.let { all.add(it) }
    val cached = downloadedJdk(s)
    if (isFile(join(cached, ".gokt-complete"))) readJdk(cached, "downloaded to ${s.home}")?.let { all.add(it) }
    all.addAll(jdksBelow(sdkmanDir(env), "SDKMAN", ::everyName))
    val where = env.run("mise", listOf("where", "java"))
    if (where != null && where.isNotEmpty()) readJdk(where.lines()[0].trim(), "mise")?.let { all.add(it) }
    all.addAll(jdksBelow(miseDir(env), "mise", ::everyName))
    all.addAll(jdksBelow(asdfDir(env), "asdf", ::everyName))
    all.addAll(jdksBelow(join(env.userHome, ".jenv", "versions"), "jenv", ::everyName))
    all.addAll(jdksBelow(join(env.userHome, ".jdks"), "IntelliJ (~/.jdks)", ::everyName))
    all.addAll(jdksBelow(gradleDir(env), "Gradle toolchain", ::everyName))
    all.addAll(systemJdks(env))
    val seen = HashMap<String, Boolean>() // Q467: no HashSet
    val unique = ArrayList<JdkInfo>()
    for (j in all) {
        val real = evalSymlinksResult(j.home).getOrNull() ?: j.home
        if (seen[real] == null) {
            seen[real] = true
            unique.add(j)
        }
    }
    return unique
}

/** A JDK of the required version or newer. */
fun usable(j: JdkInfo): Boolean = j.major >= REQUIRED_JAVA

/** A project's JDK pin: the file it is in, and the text of the pin (`temurin-25`, `25.0.1-tem`). */
class JdkPin(val file: String, val kind: String, val value: String)

private fun pinInFile(file: String, kind: String): String? {
    if (!isFile(file)) return null
    for (raw in readText(file).lines()) {
        val line = raw.trim()
        if (line.startsWith("#")) continue
        if (kind == "sdkman") {
            if (line.startsWith("java=")) return unquote(line.removePrefix("java=")).trim()
        } else if (kind == "tool-versions") {
            if (line.startsWith("java ") || line.startsWith("java\t")) {
                val words = line.substring(4).trim().split(" ")
                if (words[0].isNotEmpty()) return words[0]
            }
        } else if (line.startsWith("java") && line.substring(4).trim().startsWith("=")) {
            var rest = line.substringAfter("=").trim().removePrefix("[").trim()
            if (rest.startsWith("\"") || rest.startsWith("'")) {
                val quote = rest.substring(0, 1)
                rest = rest.substring(1)
                if (rest.contains(quote)) return rest.substringBefore(quote)
            }
        }
    }
    return null
}

/** The nearest pin of a JDK from [cwd] upwards: `.sdkmanrc` (`java=25.0.1-tem`), `mise.toml` / `.mise.toml` (`java = "temurin-25"`), `.tool-versions` (`java temurin-25.0.1`). */
fun findJdkPin(cwd: String, userHome: String): JdkPin? {
    var d = absolute(cwd)
    while (true) {
        for (name in listOf("mise.toml", ".mise.toml")) {
            val v = pinInFile(join(d, name), "mise")
            if (v != null) return JdkPin(join(d, name), "mise", v)
        }
        val tv = pinInFile(join(d, ".tool-versions"), "tool-versions")
        if (tv != null) return JdkPin(join(d, ".tool-versions"), "tool-versions", tv)
        val sd = pinInFile(join(d, ".sdkmanrc"), "sdkman")
        if (sd != null) return JdkPin(join(d, ".sdkmanrc"), "sdkman", sd)
        if (d == userHome) return null
        val up = parentOf(d)
        if (up == d) return null
        d = up
    }
}

private fun trimDashes(s: String): String {
    var a = 0
    var b = s.length
    while (a < b && s[a] == '-') a++
    while (b > a && s[b - 1] == '-') b--
    return s.substring(a, b)
}

private fun vendorWord(text: String): String {
    var i = 0
    while (i < text.length && text[i] !in '0'..'9') i++
    return trimDashes(text.substring(0, i))
}

/** True when the install directory [name] is what the pin [pin] names: `temurin-25` is `temurin-25.0.1`, `25` is `25.0.1-tem`, `25.0.1-tem` is itself. */
fun pinMatches(name: String, pin: String): Boolean {
    if (name == pin) return true
    val nv = vendorWord(name)
    val pv = vendorWord(pin)
    if (nv.isNotEmpty() && pv.isNotEmpty() && nv != pv) return false
    val nameVersion = trimDashes(name.substring(nv.length))
    val pinVersion = trimDashes(pin.substring(pv.length))
    if (pinVersion.isEmpty()) return false
    return nameVersion == pinVersion || nameVersion.startsWith("$pinVersion.") || nameVersion.startsWith("$pinVersion-") || nameVersion.startsWith("$pinVersion+")
}

/** The JDK that the pin names, found where its manager keeps JDKs; null when it is not installed. */
fun resolvePin(pin: JdkPin, env: JdkEnv): JdkInfo? {
    val label = pin.file
    val dirs = ArrayList<String>()
    if (pin.kind == "sdkman") dirs.add(sdkmanDir(env))
    else if (pin.kind == "mise") dirs.add(miseDir(env))
    else {
        dirs.add(miseDir(env))
        dirs.add(asdfDir(env))
    }
    for (d in dirs) {
        val found = jdksBelow(d, label) { pinMatches(it, pin.value) }
        if (found.isNotEmpty()) return found[0]
    }
    return null
}

/** What [resolveJdk] decided: [choice] (null: no JDK 25 anywhere), whether a person should be asked ([needsChoice]: nothing was chosen before and only manager installs exist), and every JDK found. */
class JdkResolution(val choice: JdkChoice?, val needsChoice: Boolean, val candidates: List<JdkInfo>)

private fun choiceOf(j: JdkInfo, source: String): JdkChoice = JdkChoice(j.home, source, j.major)

/**
 * The JDK to use, in this order: GOKT_JAVA_HOME (an error when it is no JDK 25); the project's pin when the JDK it names is installed and is 25 or newer;
 * the choice stored in `~/.gokt/config`; JAVA_HOME; `java` on PATH; the JDK this launcher downloaded; else the first JDK 25 of the managers and system
 * locations, marked [JdkResolution.needsChoice].
 */
fun resolveJdk(s: Settings, env: JdkEnv): JdkResolution {
    val all = discoverJdks(s, env)
    val gh = s.javaHome
    if (gh != null) {
        val m = javaMajor(gh)
        if (m < REQUIRED_JAVA) throw GoktException("GOKT_JAVA_HOME=$gh is not a JDK $REQUIRED_JAVA or newer" + if (m == 0) " (no bin/java and release file there)" else " (it is JDK $m)")
        return JdkResolution(JdkChoice(gh, "GOKT_JAVA_HOME", m), false, all)
    }
    val pin = findJdkPin(env.cwd, env.userHome)
    if (pin != null) {
        val j = resolvePin(pin, env)
        if (j != null && usable(j)) return JdkResolution(choiceOf(j, "pinned by ${pin.file}"), false, all)
    }
    val stored = configValue(s.home, "jdk")
    if (stored != null && stored.isNotEmpty()) {
        val j = readJdk(stored, "chosen")
        if (j != null && usable(j)) return JdkResolution(choiceOf(j, "chosen, stored in ${configFile(s.home)}"), false, all)
    }
    val downloaded = "downloaded to ${s.home}"
    for (name in listOf("JAVA_HOME", "java on PATH", downloaded)) {
        for (j in all) if (j.source == name && usable(j)) return JdkResolution(choiceOf(j, name), false, all)
    }
    for (j in all) if (usable(j)) return JdkResolution(choiceOf(j, j.source + ", the first found"), true, all)
    return JdkResolution(null, false, all)
}
