// P-494: assertNull / assertEquals / assertNotNull / assertSame of the stdlib's reference types, nullable and not; a failure names `null` or the value
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow

fun failure(block: () -> Unit): String {
    try {
        block()
    } catch (e: AssertionError) {
        return e.message ?: "-"
    }
    return "passed"
}

@Test
fun nulls() {
    assertNull(gate())
    val send: SendChan<Int>? = null
    val recv: RecvChan<Int>? = null
    val iterator: Iterator<Int>? = null
    val sequence: Sequence<Int>? = null
    val result: Result<Int>? = null
    val comparator: Comparator<Int>? = null
    val closeable: AutoCloseable? = null
    val bytes: ByteBuilder? = null
    val job: Job? = null
    val deferred: Deferred<Int>? = null
    val flow: Flow<Int>? = null
    assertNull(send)
    assertNull(recv, "receive side")
    assertNull(iterator)
    assertNull(sequence)
    assertNull(result)
    assertNull(comparator)
    assertNull(closeable)
    assertNull(bytes)
    assertNull(job)
    assertNull(deferred)
    assertNull(flow)
    assertEquals(send, null)
    assertEquals(iterator, iterator)
    assertEquals(sequence, sequence)
    assertEquals(job, job)
    assertSame(recv, recv)
    assertSame(comparator, comparator)
    assertSame(sequence, sequence)
    println("$send $recv $iterator $sequence $result $comparator $closeable $bytes")
    println(sequence)
    println(job)
}

@Test
fun values() {
    val a = Chan<Int>(1)
    val b = Chan<Int>(1)
    val maybe: Chan<Int>? = a
    val s: Sequence<Int> = sequenceOf(1)
    val c: Comparable<Int> = 5
    assertEquals(a, a)
    assertEquals(a, maybe)
    assertSame(maybe, a)
    assertNotEquals(a, b)
    assertNotSame(a, b)
    assertNotNull(maybe)
    assertEquals(s, s)
    assertEquals(c, c)
    println(failure { assertNull(maybe) }.startsWith("expected:<null> but was:<0x"))
    println(failure { assertEquals(a, b) }.startsWith("expected:<0x"))
    println(failure { assertSame(a, b) }.endsWith("is not same."))
    println(failure { assertNotNull(gate()) })
    println(failure { assertNotEquals(gate(), gate()) })
    println(failure { assertNotSame(gate(), gate(), "gates") })
}

@Test
fun failsWithANullableChan() {
    assertNotNull(gate(), "the gate")
}
