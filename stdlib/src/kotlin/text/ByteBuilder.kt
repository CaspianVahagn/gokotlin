@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT")

package kotlin.text

import gokotlin.internal.GoIntrinsic

// `ByteBuilder` (P-333, MK-02, not Kotlin) is the Go `*rt.ByteBuilder` of rt/bytebuilder.go (TypeMapper): `buf = append(buf, ...)` on one `[]int8`. The appends are statements
// (no chaining, as StringBuilder, Q63).

/**
 * A growable byte buffer: `append` adds bytes at the end (Go's `append`), [length] counts them, [bytes] is the content as a [ByteArray] **view** over the buffer's memory
 * (ADR-0053: no copy; a later `append` may move the buffer, and [clear] lets the next appends overwrite the bytes the view shows), [clear] empties the buffer and keeps
 * its capacity. [toByteArray] is a copy.
 */
public class ByteBuilder {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewByteBuilder(0)")
    public constructor()

    /** A buffer with room for [capacity] bytes. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewByteBuilder(\$0)")
    public constructor(capacity: Int)

    /** The number of bytes held. */
    @get:GoIntrinsic("\$0.Len()")
    public val length: Int

    @GoIntrinsic("\$0.AppendByte(\$1)", statement = true)
    public fun append(value: Byte)

    @GoIntrinsic("\$0.AppendBytes(\$1)", statement = true)
    public fun append(value: ByteArray)

    /** Appends `value[from until to]` (a range outside the array is a Go slice-bounds panic). */
    @GoIntrinsic("\$0.AppendRange(\$1, \$2, \$3)", statement = true)
    public fun append(value: ByteArray, from: Int, to: Int)

    /** Appends the UTF-8 bytes of [value]. */
    @GoIntrinsic("\$0.AppendString(\$1)", statement = true)
    public fun append(value: String)

    /** The content as a view of the buffer's memory (no copy); see the class comment. */
    @GoIntrinsic("\$0.Bytes()")
    public fun bytes(): ByteArray

    /** A copy of the content. */
    @GoIntrinsic("\$0.Copy()")
    public fun toByteArray(): ByteArray

    /** Empties the buffer and keeps its capacity. */
    @GoIntrinsic("\$0.Clear()", statement = true)
    public fun clear()
}
