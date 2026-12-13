// gokt-ext-go: testing
//
// P-285 (ADR-0038, spec 08 §6, phase 2): subtests that survive a failing assertion. A compiler-shipped extension source: `rt.Subtest` is a Go function of `rt`
// (declared `external`, as `contextWithCancel` is in `gokotlin.concurrent`), the extension is `inline`, so this file emits no Go of its own. kotlin.test stays the
// assertion API (ADR-0031); the test receives Go's `*testing.T` with `@Test fun x(t: T)` (P-284). Table tests are a plain `for` over a list of a data class.
//
// P-220: `WRONG_MODIFIER_TARGET` as in the other extensions: the IDE analyses this file as Kotlin/JVM, gokt's own analysis accepts it.
@file:Suppress("WRONG_MODIFIER_TARGET", "NOTHING_TO_INLINE", "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package gokotlin.testing

import go.testing.T
import gokotlin.GoName

/** `rt.Subtest(t, name, f)`: `t.Run(name, func(st *testing.T) { defer rt.TestRecover(st); f(st) })`. */
@GoName(name = "Subtest", pkg = "github.com/CaspianVahagn/gokotlin/rt", results = 1)
external fun rtSubtest(t: T, name: String, f: (T) -> Unit): Boolean

/**
 * `t.Run(name, ...)` for a test of `kotlin.test`: a failing assertion or any exception in [block] fails only the subtest (`--- FAIL: TestX/name`) and the other
 * subtests go on, where the same panic in a plain `t.run(name) { }` ends the test binary (a panic in another goroutine is no `rt.TestRecover`'s business).
 * Returns whether the subtest passed. [block] gets the subtest's own `T`: `st.parallel()`, `st.cleanup { }`, `st.tempDir()`.
 */
inline fun T.subtest(name: String, noinline block: (T) -> Unit): Boolean = rtSubtest(this, name, block)
