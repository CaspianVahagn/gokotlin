package server

import go.net.http.*

/** The handler of the service: `GET /hello` answers `hello <method>`. */
fun newMux(): ServeMux {
    val mux = newServeMux()!!
    mux.handleFunc("/hello") { w, r ->
        w.header().set("Content-Type", "text/plain")
        w.write("hello ${r.method}".encodeToByteArray().asList())
    }
    return mux
}
