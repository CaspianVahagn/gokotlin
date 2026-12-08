// P-126: one Kotlin source, the Go build selects the implementation (go build with CGO_ENABLED=0/1, GOOS=windows)
fun main() {
    println("driver=" + driver() + " dsn=" + dsn() + " os=" + osName())
}
