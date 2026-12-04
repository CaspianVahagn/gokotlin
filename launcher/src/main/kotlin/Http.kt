import go.crypto.sha256.new
import go.io.ReadCloser
import go.io.copy
import go.io.multiWriter
import go.io.readAll
import go.net.http.Client
import go.net.http.defaultTransport
import go.net.http.newRequest
import go.os.create
import go.os.openResult
import go.os.remove
import go.os.rename
import go.os.stderr
import go.strings.trimPrefix
import go.time.parseDuration

/** The result of a download: the SHA-256 of what was written. */
class Downloaded(val sha256: String, val bytes: Long)

private fun client(): Client {
    val c = Client()
    c.timeout = parseDuration("0s") // downloads of a JDK take minutes; a stalled connection ends with the connection
    return c
}

/**
 * Opens [url] for reading: an `http(s)://` URL is fetched (redirects followed, a status other than 200 is an error), a `file://` URL is a local file
 * (the mirrors of the tests, GOKT_MAVEN_URL=file://...).
 */
fun openUrl(url: String): ReadCloser {
    if (url.startsWith("file://")) {
        val p = trimPrefix(url, "file://")
        val f = openResult(p).getOrNull() ?: throw GoktException("cannot read $p")
        return f
    }
    val resp = try {
        client().get(url)!!
    } catch (e: GoError) {
        throw GoktException("cannot download $url: ${e.message}")
    }
    if (resp.statusCode != 200) {
        resp.body!!.close()
        throw GoktException("cannot download $url: HTTP ${resp.status}")
    }
    return resp.body!!
}

/** The whole content of [url] as text (a checksum file, a manifest). */
fun fetchText(url: String): String {
    val body = openUrl(url)
    try {
        return readAll(body).toByteArray().decodeToString()
    } finally {
        body.close()
    }
}

/**
 * Downloads [url] to [dest] through [dest].part, which is renamed when the download is complete and, with [expectedSha256], has the expected SHA-256: a file in place
 * is always a verified one. Returns the checksum.
 */
fun download(url: String, dest: String, expectedSha256: String?, what: String): Downloaded {
    note("downloading $what ($url)")
    val body = openUrl(url)
    val part = dest + ".part"
    ensureDir(parentOf(dest))
    val out = create(part)!!
    val hasher = new()!!
    val n: Long
    try {
        n = copy(multiWriter(out, hasher), body)
    } catch (e: GoError) {
        out.close()
        body.close()
        remove(part)
        throw GoktException("the download of $what failed: ${e.message}")
    }
    out.close()
    body.close()
    val sum = hex(hasher.sum(listOf()))
    if (expectedSha256 != null && sum != expectedSha256.lowercase()) {
        remove(part)
        throw GoktException("the checksum of $what does not match: expected $expectedSha256, got $sum (from $url); nothing was installed")
    }
    rename(part, dest)
    return Downloaded(sum, n)
}

/**
 * The URL that [url] redirects to once (not followed further), or [url] when it does not redirect. The Adoptium API answers with the URL of the release asset
 * at GitHub, whose `.sha256.txt` carries the checksum.
 */
fun firstRedirect(url: String): String {
    val req = newRequest("GET", url, null)!!
    val resp = try {
        defaultTransport!!.roundTrip(req)!! // the transport does not follow redirects (Client.CheckRedirect has no Kotlin form yet, gap in the launcher's notes)
    } catch (e: GoError) {
        throw GoktException("cannot reach $url: ${e.message}")
    }
    resp.body!!.close()
    if (resp.statusCode in 300..399) {
        val loc = resp.header.get("Location")
        if (loc.isNotEmpty()) return loc
    }
    return url
}

/** True when [url] answers a HEAD request with a status below 400 within [seconds]. Returns the status line or the error text. */
fun probe(url: String, seconds: String): String {
    val c = Client()
    c.timeout = parseDuration(seconds)
    return try {
        val r = c.head(url)!!
        r.body?.close()
        r.status
    } catch (e: GoError) {
        "unreachable: ${e.message}"
    }
}
