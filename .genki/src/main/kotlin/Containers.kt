import genki.dsl.*
import go.encoding.base64.stdEncoding

// The containers of the stages.

const val GO_IMAGE = "golang:1.27.2-bookworm"
const val GH_IMAGE = "gokotlin-gh-release:local"

// Tool and dependency caches, below the ignored build/ of the workspace: shared by the stages of one run, gone with it.
const val CACHE = "/workspace/build/genki-cache"

// dlv is in the first directory, mise in the second; the rest is the PATH of the image.
const val TOOL_PATH = "$CACHE/go/bin:$CACHE/home/.local/bin:/go/bin:/usr/local/go/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"

// The user of the gate stages.
const val RUNNER = "1000:1000"

// A fresh Go container on the workspace. The stage runs as root in a checkout of another user: git needs safe.directory.
fun StageScope.goContainer(block: DockerScope.() -> Unit) = docker(GO_IMAGE) {
    env("PATH", TOOL_PATH)
    env("HOME", "$CACHE/home")
    env("GOPATH", "$CACHE/go")
    env("GRADLE_USER_HOME", "$CACHE/gradle")
    gitConfig(mapOf("safe.directory" to "*"))
    block()
}

// The same container with the JDK of mise.toml, as in the Woodpecker gate, for everything that needs Gradle or Java.
fun StageScope.jdkContainer(block: DockerScope.() -> Unit) = goContainer {
    exec("sh", ".woodpecker/toolchain.sh")
    block()
}

// A gate stage on the release commit. Its steps run without root: a test needs the Go module cache to be read-only, and nothing is read-only for root.
// A debug case without dlv, or an e2e project without its modules, is a failure and not a silent skip (docs/ci.md).
fun StageScope.gate(env: Map<String, String> = mapOf(), block: DockerScope.() -> Unit) = goContainer {
    env("GOKT_STRICT_SKIP", "1")
    for ((name, value) in env) env(name, value)
    user(RUNNER)
    exec("useradd", "-o", "-u", "1000", "-M", "runner", user = "root")
    exec("chown", "-R", RUNNER, "/workspace", user = "root")
    exec("sh", ".woodpecker/toolchain.sh")
    block()
}

// A container that may push. The token is a header git sends to github.com only: it is in no url, command line or file of the workspace.
fun StageScope.pushContainer(block: DockerScope.() -> Unit) {
    val login = stdEncoding.encodeToString(("x-access-token:" + secret("GITHUB_TOKEN")).toByteArray())
    rt.addMask(login)
    docker(GO_IMAGE) {
        env("GIT_TERMINAL_PROMPT", "0")
        gitConfig(mapOf("safe.directory" to "*", "http.https://github.com/.extraheader" to "Authorization: Basic $login"))
        block()
    }
}

// Git settings as environment variables.
fun DockerScope.gitConfig(settings: Map<String, String>) {
    var n = 0
    for ((key, value) in settings) {
        env("GIT_CONFIG_KEY_$n", key)
        env("GIT_CONFIG_VALUE_$n", value)
        n++
    }
    env("GIT_CONFIG_COUNT", "$n")
}

// A command with the tools of mise.toml.
fun DockerScope.mise(vararg command: String, dir: String = "") = exec(listOf("mise", "exec", "--") + command.toList(), dir = dir)

fun DockerScope.gradle(vararg args: String) = exec(listOf("mise", "exec", "--", "./gradlew", "--console=plain") + args.toList())
