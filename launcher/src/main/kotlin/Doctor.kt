import go.os.exec.command
import go.os.exec.lookPathResult
import go.path.filepath.join
import go.strings.cut
import go.strings.trimSpace

/** The trimmed standard output of a command, or null when it cannot be run or fails. */
fun capture(name: String, args: List<String>): String? {
    val cmd = command(name, *args.toTypedArray())!!
    val out = cmd.outputResult().getOrNull() ?: return null
    return trimSpace(out.toByteArray().decodeToString())
}

/** The minor version of a Go version string `go1.27.2` (27); 0 when it cannot be read. */
fun goMinor(v: String): Int {
    val (_, rest, ok) = cut(v, "go1.")
    if (!ok) return 0
    val (minor, _, _) = cut(rest, ".")
    val (digits, _, _) = cut(minor, "rc")
    val (digits2, _, _) = cut(digits, "beta")
    return digits2.toIntOrNull() ?: 0
}

private fun row(status: String, what: String, text: String) {
    println("  ${status.padEnd(4)} ${what.padEnd(9)} $text")
}

/**
 * `gokt doctor`: what the front end needs and what it found, one line each. Returns 1 when Go is missing or too old (nothing works without it), else 0:
 * a missing JDK or compiler is not a failure, the first build fetches them (unless downloads are off, then the JDK is).
 */
fun doctor(s: Settings, cwd: String): Int {
    var failed = false
    println("gokt $GOKT_VERSION (Kotlin $KOTLIN_VERSION), home ${s.home}")
    val root = findProjectRoot(cwd)
    val pinned = if (root != null) pinnedVersion(root) else null
    val version = pinned ?: GOKT_VERSION
    if (root == null) row("--", "project", "no go.mod here or above: commands use the version of this gokt, $version")
    else if (pinned == null) row("--", "project", "$root: no gokotlin plugin line in build.gradle.kts, using the version of this gokt, $version")
    else row("ok", "project", "$root pins gokotlin $pinned (build.gradle.kts)")

    val goPath = lookPathResult("go").getOrNull()
    if (goPath == null) {
        row("FAIL", "go", "not on PATH: install Go 1.27 (https://go.dev/dl/)")
        failed = true
    } else {
        val v = capture("go", listOf("env", "GOVERSION")) ?: "unknown"
        if (goMinor(v) < 27) {
            row("FAIL", "go", "$v at $goPath is too old: gokotlin needs Go 1.27")
            failed = true
        } else {
            row("ok", "go", "$v ($goPath)")
        }
    }
    val dlv = lookPathResult("dlv").getOrNull()
    if (dlv == null) {
        row("--", "delve", "not on PATH (optional, only for gokt debug): go install github.com/go-delve/delve/cmd/dlv@latest")
    } else {
        val line = (capture("dlv", listOf("version")) ?: "").lines().firstOrNull { it.startsWith("Version:") } ?: "version unknown"
        row("ok", "delve", "$line ($dlv)")
    }

    val jdk = try {
        findJdk(s)
    } catch (e: GoktException) {
        row("FAIL", "jdk", e.message ?: "")
        failed = true
        null
    }
    if (jdk != null) {
        row("ok", "jdk", "JDK ${jdk.major} at ${jdk.home} (${jdk.source})")
    } else if (!failed) {
        if (s.noDownload) {
            row("FAIL", "jdk", "no JDK $REQUIRED_JAVA found and downloads are off (--no-download / GOKT_NO_DOWNLOAD)")
            failed = true
        } else {
            row("--", "jdk", "no JDK $REQUIRED_JAVA found: the first build downloads Temurin $REQUIRED_JAVA into ${join(s.home, "jdk")} (checksum verified)")
        }
    }

    val jvmHome = s.jvmHome
    if (jvmHome != null) {
        row("ok", "compiler", "GOKT_JVM_HOME $jvmHome (${listNames(join(jvmHome, "lib")).size} files in lib/)")
    } else if (compilerCached(s, version)) {
        row("ok", "compiler", "gokotlin $version is cached in ${jarsDir(s, version)}")
    } else {
        row("--", "compiler", "gokotlin $version is not cached: the first build downloads its jars (about 60 MB, checksums verified)")
    }
    val bind = join(s.home, "bind", version, "bin", if (go.runtime.GOOS == "windows") "bind.exe" else "bind")
    row(if (isFile(bind)) "ok" else "--", "gokt-bind", if (isFile(bind)) "$bind" else "not installed for $version: the first build runs go install github.com/CaspianVahagn/gokotlin/bind@$version")

    val base = mavenBase(s, "jitpack")
    if (base.startsWith("file://")) {
        row(if (isDirectory(base.removePrefixCompat("file://"))) "ok" else "FAIL", "network", "GOKT_MAVEN_URL $base (a local mirror)")
    } else {
        val status = probe(base + "/", "5s")
        row(if (status.startsWith("unreachable")) "warn" else "ok", "network", "$base: $status" + if (s.mavenUrl != null) " (GOKT_MAVEN_URL)" else "")
    }
    println(if (failed) "gokt doctor: problems found" else "gokt doctor: ok")
    return if (failed) 1 else 0
}

private fun String.removePrefixCompat(prefix: String): String = if (startsWith(prefix)) substring(prefix.length) else this
