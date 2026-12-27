package lib

import kotlinx.coroutines.flow.*

// P-710: the header of a library says which functions catch an exception of an `emit` that they run
suspend fun FlowCollector<Int>.quiet(v: Int) { try { emit(v) } catch (e: Exception) { println("quiet ${e is IllegalStateException}") } }
suspend fun FlowCollector<Int>.plain(v: Int) { emit(v) }
suspend fun FlowCollector<Int>.both(v: Int) { quiet(v); emit(v + 1) }
suspend fun guard(block: suspend () -> Unit) { try { block() } catch (e: Exception) { println("guard ${e is IllegalStateException}") } }
class Keeper(private val c: FlowCollector<Int>) { suspend fun put(v: Int) { try { c.emit(v) } catch (e: Exception) { println("keeper ${e is IllegalStateException}") } } }
class Plain(private val c: FlowCollector<Int>) { suspend fun put(v: Int) { c.emit(v) } }
suspend fun FlowCollector<Int>.with2(f: suspend FlowCollector<Int>.() -> Unit) { f() }
interface Step { suspend fun FlowCollector<Int>.run() }
class QuietStep : Step { override suspend fun FlowCollector<Int>.run() { quiet(1) } }
fun swallowing(): Flow<Int> = flow { quiet(1); emit(2) }
