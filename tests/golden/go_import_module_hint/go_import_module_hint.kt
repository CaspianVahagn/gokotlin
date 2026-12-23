// NG-011 (P-451): the module is github.com/nats-io/nats.go, its Kotlin package go.github.com.nats_io.nats.go
import go.github.com.nats_io.nats_go.connect

fun main() {
    println(connect("nats://localhost"))
}
