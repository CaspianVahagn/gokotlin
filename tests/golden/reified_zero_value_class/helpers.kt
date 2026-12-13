// P-289: the inline helpers, in a file of their own: a rejected type is reported at the call in the caller's file, not here
import go.encoding.json.unmarshal

inline fun <reified T> decode(text: String): T {
    var v = zeroValue<T>()
    unmarshal(text.toByteArray(), ptr(v))
    return v
}

inline fun <reified T> decodeTwice(text: String): Pair<T, T> = decode<T>(text) to decode<T>(text)
