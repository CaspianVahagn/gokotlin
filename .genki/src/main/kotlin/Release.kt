import genki.dsl.*
import go.regexp.mustCompile
import gokotlin.concurrent.*
import gokotlin.http.client
import gokotlin.http.get

// What the pipeline decides, checks and edits itself: versions, tags, the changelog, the modules of the tests.

const val REMOTE = "https://github.com/CaspianVahagn/gokotlin.git"
const val MODULE = "github.com/CaspianVahagn/gokotlin"

// The Maven version and the release tag, without `v` (ADR-0037).
fun StageScope.version(): String = param("version").removePrefix("v")

// The Go version of the same release.
fun StageScope.goVersion(): String = "v" + version()

fun StageScope.publishing(): Boolean = param("dryRun") != "true"

fun StageScope.testing(): Boolean = param("skipTests") != "true"

// A stage that makes something public: never in a dry run.
fun PipelineBuilder.publish(name: String, body: StageScope.() -> Unit) = stage(name) {
    onlyIf { publishing() }
    body()
}

fun StageScope.checkVersion() {
    if (publishing() && !testing()) error("skipTests is only for a dry run: a release runs the gate")
    if (!mustCompile("^[0-9]+\\.[0-9]+\\.[0-9]+(-[0-9A-Za-z.]+)?$").matchString(version())) error("version '${version()}' is not X.Y.Z[-pre]")
}

// A release needs its section in CHANGELOG.md. A dry run without one gets a placeholder.
fun StageScope.checkReleaseNotes() {
    val headings = listOf("## ${goVersion()}", "## ${version()}")
    val found = workspace.readText("CHANGELOG.md").lines().any { line -> headings.any { line == it || line.startsWith("$it ") } }
    if (found) return
    if (publishing()) error("CHANGELOG.md has no section '${headings[0]}': docs/release.md step 3a")
    workspace.appendText("CHANGELOG.md", "\n${headings[0]} (dry run)\n\n- dry run\n")
}

// The checkout is the head of master, and none of the tags of this version exists.
fun DockerScope.checkRemote(version: String) {
    val commits = mutableMapOf<String, String>()
    for (line in execOutput("git", "ls-remote", REMOTE).lines()) commits[line.substringAfter("\t")] = line.substringBefore("\t")
    for (tag in listOf(version, "v$version", "rt/v$version", "bind/v$version", "gokt/v$version")) {
        if ("refs/tags/$tag" in commits) error("tag $tag exists already, never reuse a tag")
    }
    val master = commits["refs/heads/master"]
    if (master != execOutput("git", "rev-parse", "HEAD")) error("this checkout is not the head of master ($master)")
}

// Sets `key=value` in a properties file. A missing key is an error.
fun StageScope.setProperty(path: String, key: String, value: String) {
    val lines = workspace.readText(path).lines()
    if (lines.none { it.startsWith("$key=") }) error("$path has no $key")
    workspace.writeText(path, lines.joinToString("\n") { if (it.startsWith("$key=")) "$key=$value" else it })
}

// Commits and tags of the pipeline are made by the author of the commit being released.
fun DockerScope.releaseIdentity(): Map<String, String> {
    val name = execOutput("git", "log", "-1", "--format=%an")
    val email = execOutput("git", "log", "-1", "--format=%ae")
    return mapOf("GIT_AUTHOR_NAME" to name, "GIT_AUTHOR_EMAIL" to email, "GIT_COMMITTER_NAME" to name, "GIT_COMMITTER_EMAIL" to email)
}

// The modules of the test projects, which the tests use offline.
// GOWORK=off: the go.work of the root does not list these projects, and go mod download would fetch the modules of the workspace instead.
// go list -m all: gokt lists the whole module graph offline, and go mod download leaves out the go.mod files of the indirect part.
fun StageScope.downloadTestModules() = goContainer {
    env("GOWORK", "off")
    for (mod in workspace.glob("tests/e2e/*/go.mod") + workspace.glob("tests/interop/*/go.mod")) {
        val project = mod.removeSuffix("/go.mod")
        exec("go", "mod", "download", dir = project)
        exec("go", "list", "-m", "-f", "{{with .Error}}{{.Err}}{{end}}", "all", dir = project)
    }
}

// Asks the Go proxy and the checksum database once for every module: the first request makes them fetch the release, which takes them
// 30 to 45 minutes. The release does not wait for it, so what is not served yet is a warning and never a failure.
fun StageScope.requestGoModules() {
    val http = client { timeout = 30.seconds }
    var missing = 0
    for (module in listOf("rt", "bind", "gokt")) {
        // the case-encoded path of MODULE
        val path = "github.com/!caspian!vahagn/gokotlin/$module"
        for (url in listOf("https://proxy.golang.org/$path/@v/${goVersion()}.info", "https://sum.golang.org/lookup/$path@${goVersion()}")) {
            try {
                http.get(ctx, url)
                log("served: $url")
            } catch (e: GoError) {
                missing++
                log("not yet: $url")
            }
        }
    }
    if (missing > 0) warn("the Go proxy does not serve all of ${goVersion()} yet, which is normal for up to 45 minutes. Check later: scripts/goproxy-prewarm.sh ${goVersion()}")
}

// The compiler that the tests run is the one of this release, not a published one.
fun DockerScope.checkCompiler(expected: String) {
    val found = execOutput("mise", "exec", "--", "cli/build/install/gokt/bin/gokt-jvm", "--version")
    if (!found.contains("gokt $expected ")) error("the compiler under test says '$found', expected gokt $expected")
}

// The tests take rt and bind from the checkout. The module cache of a run starts empty: a gokotlin module in it was downloaded by a test, which then did not test this release.
fun StageScope.warnOfPublishedModules() {
    val found = workspace.glob("build/genki-cache/go/pkg/mod/cache/download/github.com/!caspian!vahagn/gokotlin/*/@v/*.zip")
    for (file in found) warn("a test used a published gokotlin module instead of the checkout: $file")
}
