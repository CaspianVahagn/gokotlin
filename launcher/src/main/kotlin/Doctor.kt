import go.os.exec.command
import go.os.exec.lookPathResult
import go.path.filepath.join
import go.time.Second
import gokotlin.tui.Role
import gokotlin.tui.Tui

/** The trimmed standard output of a command, or null when it cannot be run or fails. */
fun capture(name: String, args: List<String>): String? {
    val cmd = command(name, *args.toTypedArray())
    val out = cmd.outputResult().getOrNull() ?: return null
    return out.decodeToString().trim()
}

/** The minor version of a Go version string `go1.27.2` (27); 0 when it cannot be read. */
fun goMinor(v: String): Int {
    if (!v.contains("go1.")) return 0
    val minor = v.substringAfter("go1.").substringBefore(".")
    val digits = minor.substringBefore("rc").substringBefore("beta")
    return digits.toIntOrNull() ?: 0
}

private fun row(status: String, what: String, text: String, tui: Tui? = null) {
    println("  ${painted(tui, status, status.padEnd(4))} ${what.padEnd(9)} $text")
}

/** [text] in the colour of the status word (pine ok, gold warn, love FAIL, muted --); unchanged without colours. */
private fun painted(tui: Tui?, status: String, text: String): String {
    if (tui == null) return text
    val role = if (status == "ok") Role.OK else if (status == "warn") Role.WARNING else if (status == "FAIL") Role.ERROR else Role.MUTED
    return tui.paint(role, text)
}

/** A line of the project section: wider name column, and the fix on a line of its own below a problem. */
private fun projectRow(f: Finding, tui: Tui?) {
    println("  ${painted(tui, statusOf(f.level), statusOf(f.level).padEnd(4))} ${f.what.padEnd(17)} ${f.message}")
    if ((f.level == Level.WARN || f.level == Level.ERROR) && f.hint.isNotEmpty()) {
        val label = if (f.fix != null) "fix:" else "todo:"
        println("       ${" ".repeat(17)} $label ${f.hint}")
    }
}

/** The command runner of the fixes: `gokt` is the JVM compiler of this launcher, everything else is started in its directory with the stdio of this process. */
fun fixRunner(s: Settings, version: String, tui: Tui?, javaHome: String?): (String, List<String>, String) -> Int = { name, args, dir ->
    if (name == "gokt") delegate(s, version, args, tui) else runInherited(name, args, gradleEnvironment(javaHome), dir)
}

/**
 * `gokt doctor`: what the front end needs and what it found, one line each. Returns 1 when Go is missing or too old (nothing works without it), else 0:
 * a missing JDK or compiler is not a failure, the first build fetches them (unless downloads are off, then the JDK is).
 */
fun doctor(
    s: Settings,
    cwd: String,
    env: JdkEnv = JdkEnv.process(cwd),
    tui: Tui? = null,
    fix: Boolean = false,
    run: ((String, List<String>, String) -> Int)? = null,
): Int {
    var failed = false
    fun show(status: String, what: String, text: String) {
        row(status, what, text, tui)
    }
    println("gokt $GOKT_GO_VERSION (Kotlin $KOTLIN_VERSION), home ${s.home}")
    val root = findProjectRoot(cwd)
    // the root of a workspace (P-172): its own build files, and a line per project
    val workspace = if (root == null) findWorkspaceRoot(cwd) else null
    val pinned = if (root != null) pinnedVersion(root) else if (workspace != null) pinnedVersion(workspace) else null
    val version = pinned ?: GOKT_VERSION
    val withoutGoMod = if (root == null) projectWithoutGoMod(cwd) else null
    if (withoutGoMod != null) {
        // P-178: a gokt.yaml without a go.mod is a broken project, not the project of a parent directory
        show("FAIL", "project", withoutGoMod)
        failed = true
    } else if (workspace != null) {
        val projects = includedProjects(workspace)
        val what = "$workspace is a workspace of ${projects.size} gokotlin project${if (projects.size == 1) "" else "s"}" + if (projects.isEmpty()) "" else " (${projects.joinToString(", ")})"
        if (pinned == null) show("--", "workspace", "$what, no plugin version in build.gradle.kts: using the version of this gokt, $version")
        else show("ok", "workspace", "$what, pins gokotlin $pinned (build.gradle.kts)")
    } else if (root == null) show("--", "project", "no go.mod here or above: commands use the version of this gokt, $version")
    else if (pinned == null) show("--", "project", "$root: no gokotlin plugin line in build.gradle.kts, using the version of this gokt, $version")
    else show("ok", "project", "$root pins gokotlin $pinned (build.gradle.kts)")

    val goPath = lookPathResult("go").getOrNull()
    if (goPath == null) {
        show("FAIL", "go", "not on PATH: install Go 1.26 or newer (https://go.dev/dl/)")
        failed = true
    } else {
        val v = capture("go", listOf("env", "GOVERSION")) ?: "unknown"
        if (goMinor(v) < 26) {
            show("FAIL", "go", "$v at $goPath is too old: gokotlin needs Go 1.26 or newer")
            failed = true
        } else {
            show("ok", "go", "$v ($goPath)")
        }
    }
    val dlv = lookPathResult("dlv").getOrNull()
    if (dlv == null) {
        show("--", "delve", "not on PATH (optional, only for gokt debug): go install github.com/go-delve/delve/cmd/dlv@latest")
    } else {
        val line = (capture("dlv", listOf("version")) ?: "").lines().firstOrNull { it.startsWith("Version:") } ?: "version unknown"
        show("ok", "delve", "$line ($dlv)")
    }

    var candidates: List<JdkInfo> = emptyList()
    val jdk = try {
        val r = resolveJdk(s, env)
        candidates = r.candidates
        r.choice
    } catch (e: GoktException) {
        show("FAIL", "jdk", e.message ?: "")
        failed = true
        null
    }
    if (jdk != null) {
        show("ok", "jdk", "JDK ${jdk.major} at ${jdk.home} (${jdk.source})")
    } else if (!failed) {
        if (s.noDownload) {
            show("FAIL", "jdk", "no JDK $REQUIRED_JAVA found and downloads are off (--no-download / GOKT_NO_DOWNLOAD)")
            failed = true
        } else {
            show("--", "jdk", "no JDK $REQUIRED_JAVA found: the first build downloads Temurin $REQUIRED_JAVA into ${join(s.home, "jdk")} (checksum verified)")
        }
    }
    // P-132 (Q353): the downloaded JDK is whichever Temurin was current at the download; say when it is not any more, and refresh it with --fix
    if (jdk != null && jdk.home == jdkHomeIn(downloadedJdk(s)) && !s.noDownload) {
        val newer = newerJdkUrl(s)
        if (newer != null) {
            show("warn", "jdk", "a newer Temurin $REQUIRED_JAVA is available (${jdkArchiveName(newer)}); the one in use is ${jdkArchiveName(downloadedJdkUrl(s) ?: "")}")
            if (fix) {
                val refreshed = downloadJdk(s)
                show("ok", "jdk", "refreshed: JDK ${refreshed.major} at ${refreshed.home}")
            } else {
                println("       ${" ".repeat(9)} fix: gokt doctor --fix or gokt setup downloads it")
            }
        }
    }
    // every JDK that the sources report, the one in use marked with * (gokt jdk --choose picks another)
    for (line in jdkLines(candidates, jdk?.home, env.userHome)) show("", "", line)

    val jvmHome = s.jvmHome
    if (jvmHome != null) {
        show("ok", "compiler", "GOKT_JVM_HOME $jvmHome (${listNames(join(jvmHome, "lib")).size} files in lib/)")
    } else if (compilerCached(s, version)) {
        show("ok", "compiler", "gokotlin $version is cached in ${jarsDir(s, version)}")
    } else {
        show("--", "compiler", "gokotlin $version is not cached: the first build downloads its jars (about 60 MB, checksums verified)")
    }
    val bind = join(s.home, "bind", version, "bin", if (go.runtime.GOOS == "windows") "bind.exe" else "bind")
    show(if (isFile(bind)) "ok" else "--", "gokt-bind", if (isFile(bind)) "$bind" else "not installed for $version: the first build runs go install github.com/CaspianVahagn/gokotlin/bind@${goVersionOf(version)}")

    val base = mavenBase(s, "jitpack")
    if (base.startsWith("file://")) {
        show(if (isDirectory(base.removePrefixCompat("file://"))) "ok" else "FAIL", "network", "GOKT_MAVEN_URL $base (a local mirror)")
    } else {
        val status = probe(base + "/", Second * 5)
        show(if (status.startsWith("unreachable")) "warn" else "ok", "network", "$base: $status" + if (s.mavenUrl != null) " (GOKT_MAVEN_URL)" else "")
    }
    val checked = root ?: workspace
    if (checked != null) {
        val readiness = ReadinessEnv(if (goPath == null) null else capture("go", listOf("env", "GOVERSION")), jdk?.major, GOKT_VERSION)
        val check = { dir: String, e: ReadinessEnv -> if (workspace != null) checkWorkspace(dir, e) else checkProject(dir, e) }
        val findings = check(checked, readiness)
        println("  ${if (workspace != null) "workspace" else "project"} readiness (${checked}):")
        for (f in findings) projectRow(f, tui)
        if (findings.any { it.level == Level.ERROR }) failed = true
        if (workspace != null) {
            println("  projects:")
            val summaries = projectSummaries(workspace, readiness, findings)
            if (summaries.isEmpty()) println("       none yet: gokt add app|lib <name> adds one")
            for (f in summaries) projectRow(f, tui)
            if (summaries.any { it.level == Level.ERROR }) failed = true
        }
        val fixes = findings.count { it.fix != null }
        if (fixes > 0) {
            val runner = run ?: fixRunner(s, version, tui, jdk?.home)
            val remaining = offerFixes(checked, readiness, findings, fix, tui, runner, check)
            if (remaining != null) {
                println("  after the fixes:")
                for (f in remaining) if (f.level == Level.WARN || f.level == Level.ERROR || f.fix != null) projectRow(f, tui)
                if (!hasProblems(remaining)) println("       all fine now")
                failed = remaining.any { it.level == Level.ERROR }
            } else {
                println("  $fixes safe fix${if (fixes == 1) "" else "es"} available: gokt doctor --fix applies ${if (fixes == 1) "it" else "them"}")
            }
        }
    }
    println(if (failed) "gokt doctor: problems found" else "gokt doctor: ok")
    return if (failed) 1 else 0
}

/**
 * The fixes of [findings] (P-102c): applied with `--fix` (each after a confirm in the interface), under `--yes` (no question), or after one question on a terminal; never silently
 * in plain mode without one of them. Applying changes the project, so it checks again after each round (a plugin version fix makes the `rt` version a finding). Returns the findings after
 * the fixes, or null when nothing was applied. [check] checks again: [checkProject], or [checkWorkspace] at the root of a workspace (P-172).
 */
fun offerFixes(
    root: String,
    env: ReadinessEnv,
    findings: List<Finding>,
    fix: Boolean,
    tui: Tui?,
    run: (String, List<String>, String) -> Int,
    check: (String, ReadinessEnv) -> List<Finding> = { dir, e -> checkProject(dir, e) },
): List<Finding>? {
    val yes = tui != null && tui.ui.yes
    var go = fix || yes
    var perFix = fix && !yes
    if (!go && tui != null && canAsk(tui)) {
        go = tui.confirm("Apply ${findings.count { it.fix != null }} safe fix(es)?", true)
        perFix = false
    }
    if (!go) return null
    var current = findings
    var applied = false
    var round = 0
    val done = ArrayList<String>()
    while (round < 3) {
        round++
        var changed = false
        for (f in current) {
            val fx = f.fix ?: continue
            // a fix that ran and is still a finding did not work: it is not run again
            if (done.contains(fx.label)) continue
            done.add(fx.label)
            if (perFix && tui != null && !tui.confirm("Fix: ${fx.label}?", true)) continue
            val error = applyFix(root, fx, run)
            if (error == null) {
                println("  fixed ${fx.label}")
                changed = true
            } else {
                println("  could not fix ${f.what}: $error")
            }
        }
        if (!changed) break
        applied = true
        current = check(root, env)
        if (current.none { it.fix != null }) break
    }
    return if (applied) current else null
}

private fun String.removePrefixCompat(prefix: String): String = if (startsWith(prefix)) substring(prefix.length) else this
