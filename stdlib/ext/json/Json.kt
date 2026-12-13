// gokt-ext-go: encoding/json io
//
// P-276 (ADR-0038, spec 08 section 2): `encoding/json` without the byte-array and pointer noise. A compiler-shipped extension source: every declaration is
// `inline`, so it emits no Go of its own. `decodeJson(target)` fills the object it is given and returns it (so Kotlin defaults of a class stay), the same shape as
// `r.json(target)` of `gokotlin.http`. Go's JSON behaviour is unchanged: unknown fields, numbers, nulls and `MarshalJSON` / `UnmarshalJSON` are Go's.
@file:Suppress("NOTHING_TO_INLINE")

package gokotlin.json

import go.encoding.json.*
import go.io.Reader
import go.io.Writer

// ---- encode

/** `string(json.Marshal(v))`: this value as compact JSON. Throws the `GoError` of `encoding/json` (an unsupported type, a failing `MarshalJSON`). */
inline fun Any?.toJson(): String = marshal(this).decodeToString()

/** `string(json.MarshalIndent(v, "", indent))`: this value as indented JSON, [indent] is two spaces unless given. */
inline fun Any?.toJsonIndented(indent: String = "  "): String = marshalIndent(this, "", indent).decodeToString()

// ---- decode: the target is passed in, filled and returned

/** `json.Unmarshal([]byte(this), target)`; [target] is an object of a `@GoTags("json")` class with `var` properties; a property the JSON does not mention keeps its value. Throws a `GoError` on invalid JSON. */
inline fun <T : Any> String.decodeJson(target: T): T {
    unmarshal(toByteArray(), target)
    return target
}

/** `json.Unmarshal([]byte(this), &m)`: the decoded map is returned (a map passed in is replaced, as in Go a nil map would be allocated). Values that are classes get Go zero values, not Kotlin defaults. */
inline fun <K, V> String.decodeJson(target: Map<K, V>): Map<K, V> {
    var m = target
    unmarshal(toByteArray(), ptr(m))
    return m
}

/** `json.Unmarshal([]byte(this), &l)`: the decoded list is returned. Elements that are classes are made by `encoding/json`: Go zero values, not Kotlin defaults. */
inline fun <E> String.decodeJson(target: List<E>): List<E> {
    var l = target
    unmarshal(toByteArray(), ptr(l))
    return l
}

/** [String.decodeJson] for bytes. */
inline fun <T : Any> ByteArray.decodeJson(target: T): T {
    unmarshal(this, target)
    return target
}

/** [String.decodeJson] for bytes. */
inline fun <K, V> ByteArray.decodeJson(target: Map<K, V>): Map<K, V> {
    var m = target
    unmarshal(this, ptr(m))
    return m
}

/** [String.decodeJson] for bytes. */
inline fun <E> ByteArray.decodeJson(target: List<E>): List<E> {
    var l = target
    unmarshal(this, ptr(l))
    return l
}

// ---- decode without a target: a Go zero value of a reified type (P-290, X5)

/**
 * `var v T; json.Unmarshal([]byte(this), &v)`: the decoded value of a collection or scalar type, `decodeJson<List<String>>()`, `<Map<String, Long>>()`, `<Int>()`, `<Long?>()`.
 * A class `T` is a diagnostic at the call (Go would make it without its constructor and defaults): use `decodeJson(User())`. JSON `null` leaves the Go zero value (for a
 * Go struct `T`, `null` gives a nil pointer, Q708). Throws a `GoError` on invalid JSON or a value of the wrong type.
 */
inline fun <reified T> String.decodeJson(): T {
    var v = zeroValue<T>()
    unmarshal(toByteArray(), ptr(v))
    return v
}

/** [String.decodeJson] for bytes. */
inline fun <reified T> ByteArray.decodeJson(): T {
    var v = zeroValue<T>()
    unmarshal(this, ptr(v))
    return v
}

/** `json.Valid([]byte(this))`. */
inline fun String.isValidJson(): Boolean = valid(toByteArray())

/** `json.Valid(this)`. */
inline fun ByteArray.isValidJson(): Boolean = valid(this)

// ---- streams

/** Reads one JSON value after another (NDJSON): `dec := json.NewDecoder(r); for dec.More() { v := make(); dec.Decode(v); block(v) }`. Each value is a fresh object from [make]. */
inline fun <T : Any> Reader.forEachJson(make: () -> T, block: (T) -> Unit) {
    val dec = newDecoder(this)
    while (dec.more()) {
        val v = make()
        dec.decode(v)
        block(v)
    }
}

/** `json.NewDecoder(r)`, configured by [configure] (`disallowUnknownFields()`, `useNumber()`). */
inline fun Reader.jsonDecoder(configure: Decoder.() -> Unit = {}): Decoder {
    val dec = newDecoder(this)
    dec.configure()
    return dec
}

/** `json.NewEncoder(w)`, configured by [configure] (`setIndent("", "  ")`, `setEscapeHTML(false)`); `.encode(v)` writes one value and a newline. */
inline fun Writer.jsonEncoder(configure: Encoder.() -> Unit = {}): Encoder {
    val enc = newEncoder(this)
    enc.configure()
    return enc
}

// ---- errors

/** The byte offset of a `*json.SyntaxError` (invalid JSON), null for any other error. */
inline val GoError.jsonSyntaxOffset: Long? get() = (err as? SyntaxError)?.offset
