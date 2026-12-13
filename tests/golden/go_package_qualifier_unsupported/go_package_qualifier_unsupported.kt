// P-295 (ADR-0051): a Go package qualifier names the package's functions, variables and constants; it is no value (Go has no package value), so every other use is an error.
import go.crypto.sha256

fun digest(p: sha256) {}

fun main() {
    val p = sha256
    with(sha256) { println(new()) }
    println(sha256.toString())
    println(sha256::class)
    println(listOf(sha256).size)
}
