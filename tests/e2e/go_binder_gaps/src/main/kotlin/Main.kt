// P-131: binder gaps with the real packages: an untyped constant (crypto/tls), `Err() error` as a value (context)
// P-160: the context constructors are non-null by default, `encoding/base64.StdEncoding` by `bind.nonNull` in gokt.yaml, `url.Parse` by its `(T, error)` result: no `!!`
import go.context.background
import go.context.withCancel
import go.crypto.tls.Config
import go.crypto.tls.VersionTLS12
import go.crypto.tls.VersionTLS13
import go.bytes.splitSeq
import go.reflect.valueOf
import go.encoding.base64.stdEncoding
import go.net.url.parse

fun main() {
    val cfg = Config()
    cfg.minVersion = VersionTLS12
    cfg.maxVersion = VersionTLS13
    println("tls ${cfg.minVersion}..${cfg.maxVersion}")

    val (ctx, cancel) = withCancel(background())
    println("before: ${ctx.err()?.message}")
    cancel()
    println("after: ${ctx.err()?.message}")
    println("base64 " + stdEncoding.encodeToString("gokotlin".encodeToByteArray()))
    println("host " + parse("https://example.com/x").host)

    // Q418: iter.Seq[[]byte] and iter.Seq[reflect.Value] (a struct by value) are Sequences of converted elements
    val parts = splitSeq("a,bc,d".toByteArray(), ",".toByteArray()).map { it.size }.toList()
    println("parts $parts")
    val ints = valueOf(3).seq().map { it.int() }.toList()
    println("seq $ints")
}
