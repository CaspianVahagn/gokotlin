package codec

class Frame(val kind: Int, val body: String)

fun encode(f: Frame): String = "${f.kind}:${f.body}"

fun decode(s: String): Frame = Frame(s.substringBefore(":").toInt(), s.substringAfter(":"))

internal fun checksum(s: String): Int = s.length

fun size(f: Frame, factor: Int = 1): Int = checksum(encode(f)) * factor
