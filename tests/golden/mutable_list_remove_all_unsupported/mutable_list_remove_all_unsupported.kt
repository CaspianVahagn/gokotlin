// P-449: removeAll / retainAll on a Go slice whose elements Kotlin holds in another form would change a copy: reported
import go.crypto.tls.Config

fun main() {
    val c = Config()
    val r = c.certificates.removeAll { it.ocspStaple.size == 0 }
    println("$r ${c.certificates.size}")
    c.certificates.retainAll { it.ocspStaple.size == 0 }
}
