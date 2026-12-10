import go.context.background
import go.crypto.tls.Conn
import go.crypto.tls.VersionTLS12
import go.crypto.tls.VersionTLS13
import go.net.http.*
import gokotlin.concurrent.*
import gokotlin.http.*

// P-98: every exported field of http.Server (Go 1.26) is set once inside one server { } block, the struct fields through their blocks.
// Nothing listens: the server is read back.
fun configured(): Server = server(":9090") {
    addr = ":9091"
    routes { get("/ping") { w, _ -> w.text("pong") } }
    disableGeneralOptionsHandler = true
    tlsConfig {
        minVersion = VersionTLS12.toUShort()
        maxVersion = VersionTLS13.toUShort()
        serverName = "example.com"
        nextProtos = mutableListOf("h2", "http/1.1")
    }
    readTimeout = 5.seconds
    readHeaderTimeout = 2.seconds
    writeTimeout = 10.seconds
    idleTimeout = 1.minutes
    maxHeaderBytes = 1 shl 20
    maxHeaderValueCount = 50
    tlsNextProto = mutableMapOf("custom" to { _: Server, _: Conn, _: Handler -> println("custom protocol") })
    connState = { conn, state -> println("conn ${conn.remoteAddr()!!.network()} ${state == StateNew}") }
    errorLog = go.log.new(go.io.discard, "http: ", 0)
    baseContext = { _ -> background() }
    connContext = { ctx, _ -> ctx }
    http2 {
        maxConcurrentStreams = 250
        maxReadFrameSize = 1 shl 15
        sendPingTimeout = 15.seconds
        pingTimeout = 500.milliseconds
        writeByteTimeout = 2.seconds
        permitProhibitedCipherSuites = false
    }
    protocols {
        setHTTP1(true)
        setHTTP2(true)
        setUnencryptedHTTP2(false)
    }
    disableClientPriority = true
}

fun main() {
    val srv = configured()
    println(srv.addr)
    println(srv.disableGeneralOptionsHandler)
    println(srv.readTimeout.seconds())
    println(srv.readHeaderTimeout.seconds())
    println(srv.writeTimeout.seconds())
    println(srv.idleTimeout.minutes())
    println(srv.maxHeaderBytes)
    println(srv.maxHeaderValueCount)
    val tls = srv.tlsConfig!!
    println("${tls.minVersion} ${tls.maxVersion} ${tls.serverName} ${tls.nextProtos}")
    println(srv.tlsNextProto.size)
    println(srv.connState != null)
    println(srv.errorLog != null)
    println(srv.baseContext != null)
    println(srv.connContext != null)
    val h2 = srv.httP2!!
    println("${h2.maxConcurrentStreams} ${h2.maxReadFrameSize} ${h2.sendPingTimeout.seconds()} ${h2.pingTimeout.milliseconds()} ${h2.writeByteTimeout.seconds()}")
    val p = srv.protocols!!
    println("${p.httP1()} ${p.httP2()} ${p.unencryptedHTTP2()}")
    println(srv.disableClientPriority)
    println(srv.handler != null)
}
