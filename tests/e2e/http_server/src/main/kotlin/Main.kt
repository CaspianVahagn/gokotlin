package server

import go.fmt.fprintf
import go.net.http.*

/** The handler of the service: `GET /hello` answers `hello <method>`. */
fun newMux(): ServeMux {
    val mux = newServeMux()!!
    mux.handleFunc("/hello") { w, r ->
        w.header().set("Content-Type", "text/plain")
        fprintf(w, "hello %s", r.method) // a ResponseWriter is an io.Writer (Q168)
    }
    return mux
}
