// P-463: a value that the binding declares non-null is checked when it is read, so its close in a `finally` is a plain `defer`.
import go.io.readAll
import go.net.http.Response
import go.net.http.httptest.newRecorder
import go.net.pipe

private fun body(resp: Response): String {
    val body = resp.body
    try {
        return readAll(body).decodeToString()
    } finally {
        try { body.close() } catch (_: Throwable) {}
    }
}

private fun checked(resp: Response): String {
    @Suppress("UNNECESSARY_NOT_NULL_ASSERTION") val body = resp.body!!
    try {
        return readAll(body).decodeToString()
    } finally {
        try { body.close() } catch (_: Throwable) {}
    }
}

private fun closed() {
    val (a, b) = pipe()
    try {
        println("pipe")
    } finally {
        try { a.close() } catch (_: Throwable) {}
    }
    try {
        println("pipe")
    } finally {
        try { b.close() } catch (_: Throwable) {}
    }
}

private fun answered(): Response {
    val rec = newRecorder()
    rec.write("hello".encodeToByteArray())
    return rec.result()!!
}

fun main() {
    println(body(answered()))
    println(checked(answered()))
    closed()
}
