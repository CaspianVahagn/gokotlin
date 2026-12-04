import go.net.http.Client
import go.net.http.Request
import go.fmt.fprintf
import go.net.http.errUseLastResponse
import go.net.http.httptest.newServer
import go.net.http.newServeMux
import go.net.http.redirect
import go.os.exec.command

// P-65: a Kotlin list is assigned to a Go slice field, a lambda to a Go function field whose signature has a slice or an `error`
fun main() {
    val cmd = command("sh", "-c", "echo \"\$GOKT_A \$GOKT_B\"")!!
    val extra = mutableListOf("GOKT_A=one")
    extra.add("GOKT_B=two")
    cmd.env = extra
    println(cmd.env.size)
    println(cmd.output().toByteArray().decodeToString().trim())

    val cmd2 = command("true")!!
    cmd2.args = mutableListOf("echo", "args field")
    cmd2.args = (cmd2.args + "again").toMutableList()
    println(cmd2.args.joinToString(" "))

    // a function field with an `error` result and a slice parameter: the policy sees the redirect and stops (the response is the redirect itself)
    val mux = newServeMux()!!
    mux.handleFunc("/a") { w, r -> redirect(w, r, "/b", 302) }
    mux.handleFunc("/b") { w, _ -> fprintf(w, "b") }
    val server = newServer(mux)!!
    try {
        var seen = 0
        val client = Client()
        client.checkRedirect = { req: Request, via: List<Request> ->
            seen += via.size
            println("redirect to " + req.url!!.path)
            errUseLastResponse
        }
        val response = client.get(server.url + "/a")!!
        println(response.status + " " + seen)
        response.body!!.close()
        client.checkRedirect = null
        val followed = client.get(server.url + "/a")!!
        println(followed.status)
        followed.body!!.close()
    } finally {
        server.close()
    }
}
