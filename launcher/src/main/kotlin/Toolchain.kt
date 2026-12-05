import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import go.errors.`is`
import go.os.create
import go.os.getenv
import go.os.mkdirTemp
import go.os.removeAll
import go.os.rename
import go.os.exec.lookPathResult
import go.path.filepath.evalSymlinksResult
import go.path.filepath.join
import go.path.filepath.dir
import go.runtime.GOOS
import go.strings.fields

const val REQUIRED_JAVA = 25
const val GOKOTLIN_GROUP = "com.github.CaspianVahagn.gokotlin"
const val JITPACK_URL = "https://jitpack.io"
const val CENTRAL_URL = "https://repo1.maven.org/maven2"

fun javaExecutable(): String = if (GOOS == "windows") "java.exe" else "java"

/** The classpath separator of this OS. */
fun pathListSeparator(): String = if (GOOS == "windows") ";" else ":"

/** The major version of the JDK at [home], read from its `release` file (no process is started); 0 when [home] is no JDK. */
fun javaMajor(home: String): Int {
    if (!isFile(join(home, "bin", javaExecutable()))) return 0
    val release = join(home, "release")
    if (!isFile(release)) return 0
    for (line in readText(release).lines()) {
        if (line.startsWith("JAVA_VERSION=")) {
            val v = line.removePrefix("JAVA_VERSION=").removePrefix("\"").removeSuffix("\"").trim()
            val num = v.substringBefore(".").substringBefore("-").substringBefore("+")
            return num.toIntOrNull() ?: 0
        }
    }
    return 0
}

/** The `Contents/Home` of a macOS JDK bundle, else [dir] itself. */
fun jdkHomeIn(dir: String): String {
    val mac = join(dir, "Contents", "Home")
    return if (isFile(join(mac, "bin", javaExecutable()))) mac else dir
}

/** Where the JDK 25 that this launcher downloaded lives (`~/.gokt/jdk/temurin-25`). */
fun downloadedJdk(s: Settings): String = join(s.home, "jdk", "temurin-25")

/** Where a JDK 25 is found without downloading, and why that one: GOKT_JAVA_HOME, JAVA_HOME, `java` on PATH, the JDK downloaded earlier. Null when there is none. */
class JdkChoice(val home: String, val source: String, val major: Int)

fun findJdk(s: Settings): JdkChoice? {
    if (s.javaHome != null) {
        val m = javaMajor(s.javaHome)
        if (m < REQUIRED_JAVA) throw GoktException("GOKT_JAVA_HOME=${s.javaHome} is not a JDK $REQUIRED_JAVA or newer" + if (m == 0) " (no bin/java and release file there)" else " (it is JDK $m)")
        return JdkChoice(s.javaHome, "GOKT_JAVA_HOME", m)
    }
    val javaHome = getenv("JAVA_HOME")
    if (javaHome.isNotEmpty()) {
        val m = javaMajor(javaHome)
        if (m >= REQUIRED_JAVA) return JdkChoice(javaHome, "JAVA_HOME", m)
    }
    val onPath = lookPathResult(javaExecutable()).getOrNull()
    if (onPath != null) {
        val real = evalSymlinksResult(onPath).getOrNull() ?: onPath
        val home = dir(dir(real))
        val m = javaMajor(home)
        if (m >= REQUIRED_JAVA) return JdkChoice(home, "java on PATH", m)
    }
    val cached = downloadedJdk(s)
    if (isFile(join(cached, ".gokt-complete"))) {
        val home = jdkHomeIn(cached)
        val m = javaMajor(home)
        if (m >= REQUIRED_JAVA) return JdkChoice(home, "downloaded to ${s.home}", m)
    }
    return null
}

/** A JDK 25: a found one, else the Temurin 25 download (unless downloads are off). */
fun ensureJdk(s: Settings): JdkChoice {
    val found = findJdk(s)
    if (found != null) return found
    if (s.noDownload) throw GoktException("no JDK $REQUIRED_JAVA found (GOKT_JAVA_HOME, JAVA_HOME, java on PATH) and downloads are off (--no-download / GOKT_NO_DOWNLOAD): install a JDK $REQUIRED_JAVA or unset the option")
    return downloadJdk(s)
}

/**
 * Downloads Temurin 25 into `~/.gokt/jdk/temurin-25` (ADR-0033 #3). The archive URL is the one the Adoptium API redirects to (GitHub release asset), or GOKT_JDK_URL;
 * the SHA-256 comes from `<archive url>.sha256.txt`, which Temurin publishes next to every archive, and is checked before the archive is unpacked.
 */
fun downloadJdk(s: Settings): JdkChoice {
    val url = s.jdkUrl ?: firstRedirect("https://api.adoptium.net/v3/binary/latest/$REQUIRED_JAVA/ga/${adoptiumOs()}/${adoptiumArch()}/jdk/hotspot/normal/eclipse")
    val sums = fields(fetchText("$url.sha256.txt"))
    if (sums.isEmpty() || sums[0].length != 64) throw GoktException("$url.sha256.txt does not hold a SHA-256 checksum")
    val jdkRoot = join(s.home, "jdk")
    ensureDir(jdkRoot)
    val work = mkdirTemp(jdkRoot, "download-")
    try {
        val zip = url.endsWith(".zip")
        val archive = join(work, if (zip) "jdk.zip" else "jdk.tar.gz")
        note("downloading Temurin JDK $REQUIRED_JAVA")
        download(url, archive, sums[0], "Temurin JDK $REQUIRED_JAVA")
        val unpacked = join(work, "unpacked")
        if (verboseOutput()) note("unpacking the JDK")
        if (zip) extractZip(archive, unpacked) else extractTarGz(archive, unpacked)
        val tops = listNames(unpacked)
        if (tops.size != 1) throw GoktException("the JDK archive has ${tops.size} top-level entries, expected one directory")
        val target = downloadedJdk(s)
        removeAll(target)
        rename(join(unpacked, tops[0]), target)
        writeText(join(target, ".gokt-complete"), "$url\n${sums[0]}\n")
    } finally {
        removeAll(work)
    }
    val home = jdkHomeIn(downloadedJdk(s))
    val m = javaMajor(home)
    if (m < REQUIRED_JAVA) throw GoktException("the downloaded JDK at $home is not JDK $REQUIRED_JAVA (found $m)")
    return JdkChoice(home, "downloaded to ${s.home}", m)
}

/** One jar of the compiler's runtime classpath (a line of `classpath.txt` in `cli-<v>-classpath.jar`). */
class JarEntry(val repo: String, val group: String, val artifact: String, val version: String, val sha256: String) {
    val fileName: String get() = "$artifact-$version.jar"
}

fun mavenBase(s: Settings, repo: String): String {
    val mirror = s.mavenUrl
    if (mirror != null) return mirror.removeSuffix("/")
    return if (repo == "jitpack") JITPACK_URL else CENTRAL_URL
}

fun artifactUrl(base: String, group: String, artifact: String, version: String, suffix: String): String =
    "$base/${group.replace(".", "/")}/$artifact/$version/$artifact-$version$suffix"

/** The manifest is the entry `classpath.txt` of a jar: JitPack serves jars, POMs and `.module` files only (P-85; a `.txt` was dropped in v0.2.0-alpha.3). */
fun manifestUrl(s: Settings, version: String): String = artifactUrl(mavenBase(s, "jitpack"), GOKOTLIN_GROUP, "cli", version, "-classpath.jar")

/** Downloads the manifest jar of [version] into [work] and returns its `classpath.txt`. */
fun fetchManifest(s: Settings, version: String, work: String): String {
    val jar = join(work, "classpath.jar")
    download(manifestUrl(s, version), jar, null, "the classpath manifest of $version")
    val unpacked = join(work, "classpath")
    extractZip(jar, unpacked)
    val text = join(unpacked, "classpath.txt")
    if (!isFile(text)) throw GoktException("${manifestUrl(s, version)} has no classpath.txt")
    val content = readText(text)
    removeAll(unpacked)
    removeAll(jar)
    return content
}

fun parseManifest(text: String): List<JarEntry> {
    val entries = mutableListOf<JarEntry>()
    for (raw in text.lines()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) continue
        val f = fields(line)
        if (f.size != 5 || f[4].length != 64) throw GoktException("the classpath manifest has a line that is not '<repo> <group> <artifact> <version> <sha256>': $line")
        entries.add(JarEntry(f[0], f[1], f[2], f[3], f[4]))
    }
    if (entries.isEmpty()) throw GoktException("the classpath manifest is empty")
    return entries
}

/** The directory of the compiler jars of [version]. */
fun jarsDir(s: Settings, version: String): String = join(s.home, "jars", version)

fun compilerCached(s: Settings, version: String): Boolean = isFile(join(jarsDir(s, version), ".gokt-complete"))

/**
 * The classpath of the compiler of [version]: the jars below `~/.gokt/jars/<version>`, downloaded on the first use. The list comes from the manifest that the release
 * publishes next to the cli jar (`cli-<v>-classpath.jar`, ADR-0033 amendment, P-85); every jar is checked against the SHA-256 in it before it is placed.
 */
fun ensureCompiler(s: Settings, version: String): String {
    val jvmHome = s.jvmHome
    if (jvmHome != null) {
        val lib = join(jvmHome, "lib")
        val jars = listNames(lib).filter { it.endsWith(".jar") }
        if (jars.isEmpty()) throw GoktException("GOKT_JVM_HOME=$jvmHome has no lib/*.jar: it must be an installed JVM distribution (./gradlew :cli:installDist)")
        return jars.map { join(lib, it) }.joinToString(pathListSeparator())
    }
    val dir = jarsDir(s, version)
    if (!compilerCached(s, version)) {
        val part = dir + ".part"
        removeAll(part)
        ensureDir(part)
        val entries = parseManifest(fetchManifest(s, version, part))
        note("fetching the compiler $version: ${entries.size} jars")
        // the jars are independent: one goroutine each (kotlinx.coroutines of the dialect); the first failure cancels the others and ends the build with its message
        // each jar writes its own size slot, so that the summary needs no shared counter
        val sizes = LongArray(entries.size)
        runBlocking {
            coroutineScope {
                for (i in entries.indices) {
                    val e = entries[i]
                    launch {
                        val url = artifactUrl(mavenBase(s, e.repo), e.group, e.artifact, e.version, ".jar")
                        sizes[i] = download(url, join(part, e.fileName), e.sha256, e.fileName).bytes
                    }
                }
            }
        }
        var total = 0L
        for (n in sizes) total += n
        note("compiler $version ready: ${entries.size} jars, ${megabytes(total)}")
        writeText(join(part, "classpath.txt"), entries.joinToString("") { it.fileName + "\n" })
        writeText(join(part, ".gokt-complete"), version + "\n")
        removeAll(dir)
        rename(part, dir)
    }
    return readText(join(dir, "classpath.txt")).lines().filter { it.isNotEmpty() }.map { join(dir, it) }.joinToString(pathListSeparator())
}
