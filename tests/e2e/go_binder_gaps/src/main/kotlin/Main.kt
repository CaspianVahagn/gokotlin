// P-131: binder gaps with the real packages: an untyped constant (crypto/tls), `Err() error` as a value (context)
import go.context.background
import go.context.withCancel
import go.crypto.tls.Config
import go.crypto.tls.VersionTLS12
import go.crypto.tls.VersionTLS13
import go.bytes.splitSeq
import go.reflect.valueOf

fun main() {
    val cfg = Config()
    cfg.minVersion = VersionTLS12
    cfg.maxVersion = VersionTLS13
    println("tls ${cfg.minVersion}..${cfg.maxVersion}")

    val (ctx, cancel) = withCancel(background())
    println("before: ${ctx!!.err()?.message}")
    cancel!!()
    println("after: ${ctx!!.err()?.message}")

    // Q418: iter.Seq[[]byte] and iter.Seq[reflect.Value] (a struct by value) are Sequences of converted elements
    val parts = splitSeq("a,bc,d".encodeToByteArray().toList(), ",".encodeToByteArray().toList()).map { it.size }.toList()
    println("parts $parts")
    val ints = valueOf(3)!!.seq()!!.map { it.int() }.toList()
    println("seq $ints")
}
