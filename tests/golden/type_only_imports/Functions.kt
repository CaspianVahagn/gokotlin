package holders

typealias Writer = (StringBuilder) -> Unit

fun each(parts: List<Part>, writer: Writer): List<Writer> = parts.map { p -> { out -> p.writeTo(out); writer(out) } }
