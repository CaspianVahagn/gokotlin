// P-165 (GK-028): a Go package is not a qualifier. `import go.crypto.sha256` gives one diagnostic at the import, not the unresolved uses of `sha256` too.
import go.crypto.sha256

fun main() {
    val h = sha256.new()
    println(h != null)
}
