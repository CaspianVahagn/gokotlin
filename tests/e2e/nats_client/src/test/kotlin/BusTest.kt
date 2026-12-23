package bus

import go.github.com.nats_io.nats.go.Conn
import go.github.com.nats_io.nats.go.Header
import go.github.com.nats_io.nats.go.connect
import go.github.com.nats_io.nats.go.newMsg
import go.github.com.nats_io.nats.go.subscribeResult
import go.github.com.nats_io.nats_server.v2.server.Options
import go.github.com.nats_io.nats_server.v2.server.RANDOM_PORT
import go.github.com.nats_io.nats_server.v2.server.newServer
import gokotlin.concurrent.seconds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// P-441 (NG-012): the official NATS client from Kotlin tests, against a nats-server that runs in the test process
private fun onServer(block: (Conn) -> Unit) {
    val options = Options()
    options.host = "127.0.0.1"
    options.port = RANDOM_PORT
    options.noLog = true
    options.noSigs = true
    val server = newServer(options)
    go { server.start() }
    assertTrue(server.readyForConnections(10.seconds))
    try {
        val nc = connect(server.clientURL())
        try {
            block(nc)
        } finally {
            nc.close()
        }
    } finally {
        server.shutdown()
    }
}

@Test
fun `a lambda handler receives what is published`() = onServer { nc ->
    val got = Chan<String>(4)
    nc.subscribe("greet.*") { m -> got.send("${m.subject}=${m.data.decodeToString()}") }
    nc.publish("greet.a", "hello".toByteArray())
    val msg = newMsg("greet.b")
    msg.data = "with a header".toByteArray()
    msg.header = Header()
    msg.header.set("X-Kind", "test")
    nc.publishMsg(msg)
    nc.flush()
    assertEquals("greet.a=hello", got.receive())
    assertEquals("greet.b=with a header", got.receive())
}

@Test
fun `request and reply through a queue group`() = onServer { nc ->
    answer(nc, "upper") { it.uppercase() }
    val r = nc.request("upper", "quiet".toByteArray(), 5.seconds)
    assertEquals("QUIET", r.data.decodeToString())
}

@Test
fun `no responder is a failure of the Result twin`() = onServer { nc ->
    val r = nc.requestResult("nobody", "x".toByteArray(), 5.seconds)
    assertTrue(r.isFailure)
    assertEquals("nats: no responders available for request", r.exceptionOrNull()?.message)
}

// the twin of a method of the Go interface JetStream with a handler (`MsgHandler`, a typealias of a function type): the declaration that broke the whole package
@Test
fun `the Result twin of a JetStream method takes a lambda`() = onServer { nc ->
    val r = nc.jetStream()!!.subscribeResult("orders", { m -> println(m.subject) })
    assertTrue(r.isFailure) // this server has no JetStream
}
