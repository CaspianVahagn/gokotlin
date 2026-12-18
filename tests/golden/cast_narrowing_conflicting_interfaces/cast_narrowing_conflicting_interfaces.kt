import go.io.Reader
import go.strings.newReader

// P-386 (Q886): the narrowing forms of a test between two interfaces whose Go method sets have a method of the same Go name with different signatures
// (`Size() int` / `Size() int64`): `go vet` rejects `s.(Counted)` ("impossible type assertion"), so the narrowing `if`, the smart cast after it and the
// type switch assert on `any(s)`, which vet accepts. No Go type implements both, so the test is false at run time; it stays a test all the same.
// A compatible pair (or a subtype) keeps the assertion on the operand itself.
interface Sized {
    fun size(): Int
}

interface Counted {
    fun size(): Long
    fun count(): Long
}

// a subtype of Sized: `s.(Box)` is fine
interface Box : Sized {
    fun open(): Boolean
}

// unrelated to Sized, no method of the same Go name: `s.(Tagged)` is fine
interface Tagged {
    fun tag(): String
}

// `Read(n int) int` and io.Reader's `Read(p []byte) (int, error)`
interface Chunked {
    fun read(n: Int): Int
}

// a member of a generic interface: its Go signature depends on the type arguments, so the pair is not known to be compatible and the narrowing forms go
// through `any`; here a Go type implements both (`Get() int`), and the test is true
interface Source<T> {
    fun get(): T
}

interface Getter {
    fun get(): Int
    fun twice(): Int = get() * 2
}

class Ints(val n: Int) : Source<Int>, Getter {
    override fun get(): Int = n
}

class Plain(val n: Int) : Source<Int> {
    override fun get(): Int = n
}

class SizedOnly(val n: Int) : Sized {
    override fun size(): Int = n
}

class CountedOnly(val n: Long) : Counted {
    override fun size(): Long = n
    override fun count(): Long = n * 10
}

class OpenBox(val n: Int) : Box {
    override fun size(): Int = n
    override fun open(): Boolean = n > 0
}

class TaggedSized(val n: Int) : Sized, Tagged {
    override fun size(): Int = n
    override fun tag(): String = "t$n"
}

class Holder(val s: Sized)

fun log(s: String): Int {
    println("log $s")
    return s.length
}

// the narrowing `if` of a parameter, without and with a read of the narrowed value
fun narrow(s: Sized): Int = if (s is Counted) 1 else 0

fun narrowRead(s: Sized): Long {
    if (s is Counted) return s.count()
    return s.size().toLong()
}

// of a nullable parameter
fun narrowNullable(s: Sized?): String = if (s is Counted) "counted ${s.count()}" else "not counted"

// of a local val
fun narrowLocal(n: Int): Long {
    val s: Sized = if (n > 0) SizedOnly(n) else OpenBox(n)
    if (s is Counted) return s.count()
    return -1L
}

// of a stable property (P-378)
fun narrowProperty(h: Holder): Long {
    if (h.s is Counted) return h.s.count()
    return h.s.size().toLong()
}

// a conjunction with an else (P-370) and without one
fun narrowAnd(s: Sized, min: Long): String {
    if (s is Counted && s.count() > min) return "big"
    else return "small ${s.size()}"
}

fun narrowAndNoElse(s: Sized, min: Long): String {
    if (log("first") > 0 && s is Counted && s.count() > min) return "big"
    return "small"
}

// a conjunction with an else that is a value: one `if` with the else once (P-370)
fun narrowAndValue(s: Sized, min: Long): String {
    val r = if (s is Counted && s.count() > min) "big ${s.count()}" else "small ${s.size()}"
    return r
}

// the else-if chain keeps its order
fun chain(s: Sized): String {
    if (s is Counted) return "counted ${s.count()}"
    else if (s is Box) return "box ${s.open()}"
    else if (s is Tagged) return "tagged ${s.tag()}"
    return "sized ${s.size()}"
}

// the smart cast after `!is`: an assertion of its own
fun smartCast(s: Sized): Long {
    if (s !is Counted) return -1L
    return s.count()
}

fun smartCastProperty(h: Holder): Long {
    if (h.s !is Counted) return -2L
    return h.s.count()
}

// the type switch: a conflicting case makes the switch assert on `any(s)`; the else branch still reads `s` as a Sized
fun switch(s: Sized): String = when (s) {
    is Counted -> "counted ${s.count()}"
    is Box -> "box ${s.open()} ${s.size()}"
    is Tagged -> "tagged ${s.tag()}"
    else -> "sized ${s.size()}"
}

fun switchSubject(n: Int): String = when (val s: Sized = if (n > 0) SizedOnly(n) else OpenBox(-n)) {
    is Counted -> "counted ${s.count()}"
    else -> "sized ${s.size()}"
}

// a nullable subject: null is no Counted, `case nil` still takes it
fun switchNullable(s: Sized?): String = when (s) {
    null -> "null"
    is Counted -> "counted ${s.count()}"
    else -> "sized ${s.size()}"
}

fun switchNullableCase(s: Sized?): String = when (s) {
    is Counted? -> "counted or null ${s?.count()}"
    else -> "sized ${s.size()}"
}

fun switchProperty(h: Holder): String = when (h.s) {
    is Counted -> "counted ${h.s.count()}"
    is Box -> "box ${h.s.open()}"
    else -> "sized ${h.s.size()}"
}

// compatible pairs keep the assertion on the operand
fun compatible(s: Sized): String {
    if (s is Box) return "box ${s.open()}"
    if (s is Tagged) return "tagged ${s.tag()}"
    return "sized"
}

fun compatibleSwitch(s: Sized): String = when (s) {
    is Box -> "box ${s.open()}"
    is Tagged -> "tagged ${s.tag()}"
    else -> "sized ${s.size()}"
}

// a Counted operand tested for Sized: the same pair the other way round
fun reverse(c: Counted): String = if (c is Sized) "sized ${c.size()}" else "counted ${c.count()}"

// a Go interface of a binding on either side
fun readerNarrow(r: Reader): String = if (r is Chunked) "chunked ${r.read(1)}" else "reader"

fun chunkedSwitch(c: Chunked): String = when (c) {
    is Reader -> "reader"
    else -> "chunked ${c.read(2)}"
}

// a generic operand
fun sourceNarrow(s: Source<Int>): Int = if (s is Getter) s.twice() else s.get()

fun sourceSwitch(s: Source<Int>): String = when (s) {
    is Getter -> "getter ${s.twice()}"
    else -> "source ${s.get()}"
}

fun main() {
    val sized = SizedOnly(3)
    val box = OpenBox(2)
    val tagged = TaggedSized(4)
    println("narrow: ${narrow(sized)} ${narrow(box)}")
    println("narrow read: ${narrowRead(sized)} ${narrowRead(tagged)}")
    println("narrow nullable: ${narrowNullable(sized)}, ${narrowNullable(null)}")
    println("narrow local: ${narrowLocal(1)} ${narrowLocal(-1)}")
    println("narrow property: ${narrowProperty(Holder(sized))}")
    println("narrow and: ${narrowAnd(sized, 0L)}, ${narrowAnd(box, 5L)}")
    println("narrow and no else: ${narrowAndNoElse(sized, 0L)}")
    println("narrow and value: ${narrowAndValue(sized, 0L)}, ${narrowAndValue(box, 5L)}")
    println("chain: ${chain(sized)}, ${chain(box)}, ${chain(tagged)}")
    println("smart cast: ${smartCast(sized)} ${smartCastProperty(Holder(box))}")
    println("switch: ${switch(sized)}, ${switch(box)}, ${switch(tagged)}")
    println("switch subject: ${switchSubject(2)}, ${switchSubject(-3)}")
    println("switch nullable: ${switchNullable(sized)}, ${switchNullable(null)}, ${switchNullableCase(box)}, ${switchNullableCase(null)}")
    println("switch property: ${switchProperty(Holder(sized))}, ${switchProperty(Holder(box))}")
    println("compatible: ${compatible(box)}, ${compatible(tagged)}, ${compatible(sized)}")
    println("compatible switch: ${compatibleSwitch(box)}, ${compatibleSwitch(tagged)}, ${compatibleSwitch(sized)}")
    println("reader: ${readerNarrow(newReader("abc"))}, ${chunkedSwitch(object : Chunked { override fun read(n: Int): Int = n + 1 })}")
    println("source: ${sourceNarrow(Ints(4))}, ${sourceSwitch(Ints(5))}, ${sourceSwitch(Plain(6))}")
    println("reverse: ${reverse(CountedOnly(7))}")
}
