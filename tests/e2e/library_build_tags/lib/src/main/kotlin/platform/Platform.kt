package platform

// in every selection: it names what each variant declares
fun describe(): String = "driver=" + driver() + " dsn=" + dsn() + " os=" + osName()

// inlined into the program, which calls the variant's driver() from its own Go
inline fun banner(prefix: String = "[", suffix: () -> String = { "]" }): String = prefix + driver() + suffix()

// a map key of the program: its key struct is made on the program's demand
data class Endpoint(val host: String, val port: Int)
