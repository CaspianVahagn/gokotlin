import go.os.getenv
import go.path.filepath.join
import go.runtime.GOARCH
import go.runtime.GOOS

/** What the environment says about where things live and whether the network may be used. */
class Settings(
    /** `~/.gokt` (GOKT_HOME): the JDK, the compiler jars per version, `gokt-bind` per version. */
    val home: String,
    /** `--no-download` / GOKT_NO_DOWNLOAD=1: never fetch a JDK (the jars and `gokt-bind` are still fetched: they are the compiler). */
    val noDownload: Boolean,
    /** GOKT_MAVEN_URL: one repository (http(s):// or file://) for the gokotlin jars and for the third-party jars, instead of JitPack and Maven Central. */
    val mavenUrl: String?,
    /** GOKT_JDK_URL: the JDK archive to download instead of the Adoptium one; its checksum is read from `<url>.sha256.txt`. */
    val jdkUrl: String?,
    /** GOKT_JAVA_HOME: a JDK 25 that is used as it is. */
    val javaHome: String?,
    /** GOKT_JVM_HOME: an installed JVM distribution (`cli/build/install/gokt`, `./gradlew :cli:installDist`); its `lib/` is the classpath. Development and the release dry run. */
    val jvmHome: String?,
    /** P-252c: the compiler of the JVM front end that started this `gokt` (`gokt-jvm`, the Gradle plugin, the tests): compile requests go there ([CompileServer]). */
    val compileServer: CompileServer? = null,
) {
    companion object {
        fun fromEnvironment(noDownloadFlag: Boolean): Settings {
            val configured = getenv("GOKT_HOME")
            val home = if (configured.isNotEmpty()) configured else join(homeDir(), ".gokt")
            return Settings(
                home,
                noDownloadFlag || getenv("GOKT_NO_DOWNLOAD") == "1",
                getenv("GOKT_MAVEN_URL").ifEmpty { null },
                getenv("GOKT_JDK_URL").ifEmpty { null },
                getenv("GOKT_JAVA_HOME").ifEmpty { null },
                getenv("GOKT_JVM_HOME").ifEmpty { null },
                CompileServer.fromEnvironment(),
            )
        }
    }
}

/** The `os` and `arch` words of the Adoptium API for this machine. */
fun adoptiumOs(): String = when (GOOS) {
    "linux" -> "linux"
    "darwin" -> "mac"
    "windows" -> "windows"
    else -> throw GoktException("no Temurin JDK is published for $GOOS: set JAVA_HOME to a JDK 25")
}

fun adoptiumArch(): String = when (GOARCH) {
    "amd64" -> "x64"
    "arm64" -> "aarch64"
    else -> throw GoktException("no Temurin JDK is published for $GOARCH: set JAVA_HOME to a JDK 25")
}
