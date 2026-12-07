import go.fmt.println
import go.time.sleep
import gokotlin.concurrent.milliseconds
import gokotlin.tui.Answer
import gokotlin.tui.Tui

/** A JDK of the demo: a Kotlin class as the type of a select (Go's `*Jdk`). */
class Jdk(val path: String, val version: String)

/** The answers of the demo form. */
class DemoAnswers(
    val jdk: Answer<Jdk>,
    val shell: Answer<String>,
    val tools: Answer<List<String>>,
    val ok: Answer<Boolean>,
    val name: Answer<String>,
)

/**
 * `gokt tui-demo` (hidden): every widget of `gokotlin.tui` once, the manual check of the interface on a terminal (also a light one: `GOKT_THEME=light`), with
 * `--plain` (prompts as lines), `--yes` (defaults) and `--accessible`. Prints the answers on stdout as `key=value` lines at the end.
 */
fun tuiDemo(tui: Tui): Int {
    val a = tui.form {
        onDefault("gokt: tui-demo took the defaults (non-interactive)")
        group("gokt tui-demo", "every widget of gokotlin.tui") {
            note("Setup", "A Kotlin class and a String as the type of a select, a multi-select, a confirm and a validated input.")
            val jdk = select<Jdk>("Which JDK?", "a Kotlin class as T") {
                option("Temurin 25 (download)", Jdk("download", "25"), default = true)
                option("SDKMAN 25.0.1", Jdk("/home/user/.sdkman/candidates/java/25.0.1", "25.0.1"))
                option("System 21", Jdk("/usr/lib/jvm/java-21", "21"))
            }
            val shell = select<String>("Which shell?") {
                option("bash", "bash")
                option("zsh", "zsh", default = true)
                option("fish", "fish")
            }
            val tools = multiSelect<String>("Which tools?") {
                option("Go", "go", default = true)
                option("Delve", "dlv")
                option("Gradle", "gradle", default = true)
            }
            val ok = confirm("Download 190 MB?", default = true)
            val name = input("Project name", "demo") {
                placeholder = "demo"
                validate { if (it.isEmpty()) "a name is required" else null }
            }
            DemoAnswers(jdk, shell, tools, ok, name)
        }
    }
    tui.withSpinner("Unpacking the JDK", "gokt: unpacking the JDK") { sleep(900.milliseconds) }
    tui.progress(100L, "Downloading", "gokt: downloading") { p ->
        for (i in 1..100) {
            p.set(i.toLong())
            sleep(12.milliseconds)
        }
    }
    println("jdk=" + a.jdk.value.path + " " + a.jdk.value.version)
    println("shell=" + a.shell.value)
    println("tools=" + a.tools.value.joinToString(","))
    println("confirm=" + a.ok.value)
    println("name=" + a.name.value)
    return 0
}
