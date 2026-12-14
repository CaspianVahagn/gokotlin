# P-309 · `ptr` of an inline function's parameter or receiver silently takes the address of a temporary copy

| Field | Value |
|---|---|
| Stage / WP | bug (silently wrong Go), found 2026-12-14 while probing a postfix pointer syntax |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md "Interop intrinsics (S5-05)" (`ptr` takes an addressable operand, Q152); docs/spec/06-go-interop.md; CLAUDE.md conventions (never silently wrong Go) |

## Goal
A `ptr(...)` whose operand, after inlining, is an inliner temporary holding a **copy** of the caller's argument is either the address of the caller's own variable / field / element, or a diagnostic at the call site. Never `&_t1` of a copy.

## Repro (sentinel, v0.8.1 master `28f86e9`, scratch project `/tmp/dollar/p`)
```kotlin
import go.fmt.sscan

inline val <T> T.`$`: Ptr<T>
    get() = ptr(this)

class Stats { var hits = 0L }

fun main() {
    val xs = mutableListOf(1L, 2L)
    sscan("42", xs[1].`$`)        // Go: _t1 := xs[1]; fmt.Sscan("42", &_t1)   -> xs[1] stays 2
    val s = Stats()
    sscan("7", s.hits.`$`)        // Go: _t2 := s.Hits; fmt.Sscan("7", &_t2)   -> s.hits stays 0
    var n = 0L
    sscan("1", n.`$`)             // Go: fmt.Sscan("1", &n)                       -> correct (variable substituted)
}
```
The same with a plain function: `inline fun <T> addr(x: T): Ptr<T> = ptr(x)`; `sscan("42", addr(xs[1]))`. Prints `2 0` where the reader expects `42 7`.

Non-inline variant (`val <T> T.`$`: Ptr<T> get() = ptr(this)`): Go `func Any_get_[T any](r T) *T { return &r }`, `fmt.Sscan("42", Any_get_(n))` prints 0. That follows the documented semantics (`ptr` of a parameter is the parameter's address), but returning it is never what the author meant.

## Scope
- in: `IrToGo` `ptr` handling (~`IrToGo.kt:3611-3616`, the addressable check) and the inliner's parameter binding (`lower/ReturnableBlocks.kt`, how an inline argument becomes a temporary vs. is substituted): when the operand of `ptr` is a temporary that the inliner made for an inline function's value parameter or extension receiver, decide:
  - **preferred:** if the argument expression at the call site is itself addressable by the existing rule (a local `var`/parameter, a field of a program class with a default getter, a list / array element) and the temporary is never written and the argument has no side effects that the substitution would repeat or reorder, address the original (`&xs[1]`, `&s.Hits`), as the local-variable case already does;
  - otherwise a `GoktDiagnostic` at the call site (`.kt:line:col` of the call in the user's file, not of the inline body): `ptr` of the parameter `x` of the inline function `f` takes the address of a copy; pass a variable, a field or an element, or call `ptr` at the call site.
- in: a **warning** for `ptr` of a value parameter (or extension receiver) of a non-inline function whose pointer leaves the function (returned, stored in a field or a captured variable): it points to the function's own copy.
- in: `docs/dialect.md` `ptr` rules (inline parameters, the warning); docs site `interop/pointers.mdx` pitfalls (list the change in the report if the docs repo is not to be touched).
- out: any new pointer syntax (P-310), the getter Go name `Any_get_` of a backticked `$` property.

## Acceptance criteria
- [x] golden (stdout) for the addressable cases: `addr(xs[1])`, `addr(s.hits)`, `addr(n)`, the inline extension property form, and a nested inline call passing the parameter on; Go is `&xs[1]`, `&s.Hits`, `&n`; the `.out` shows the writes
- [x] diagnostic golden for a non-addressable argument through an inline parameter (`addr(f())`, `addr(xs[i++])` or another side-effecting argument, a `Map` element), reported at the call site
- [x] warning case for the non-inline returned `ptr(param)`
- [x] existing goldens `ptr_deref`, `ptr_field_index`, `intrinsic*`, `sql_dsl`, `json_dsl`, `exec_dsl`, `fs_dsl` unchanged (the DSLs call `ptr` inside inline bodies on their own locals, which stays fine)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Silently wrong output: priority over feature work. The DSL `zeroValue<T>()` + `ptr(v)` pattern (`decodeJson`, `queryValue`) takes the address of a local declared in the inline body, not of a parameter: it must keep working.

## Completion note (2026-12-14)
- Summary: `ReturnableBlocks.pointersToArguments` (new, runs after `prepare`, before any collapse) resolves every `ptr(v)` whose `v` is a parameter / receiver of an inlined function (or a parameter of a lambda of the callee's own code) through the inliner's copies (`x = tmp0`, `tmp0 = <argument>` of the `INLINE_ARGS_CONTAINER`, a parameter passed on to a nested inline function) to the caller's argument, and checks that the copies are read only by `ptr` (or bind another copy):
  - argument a variable or a parameter of the caller: the `ptr`s read it (`&n`, `&p`); value reads of the parameter read it too when it is a `val` / a parameter (the substitution `collapse` already made for a `val`);
  - argument a field with a default getter of a non-stub class or a list / array element whose receiver and index are constants, objects, `val`s, parameters, final `val` fields of such, or `var`s nothing assigns inside the call / in a lambda of the function / through a `ptr` (`stable`, `unwritten`): the root copy is marked (`locations`) and `collapse` replaces it by the argument at each `ptr` (`&xs[1]`, `&s.Hits`, `&(*g.Cells)[j]`); `InlinedPointers` gives IrToGo the P-309 wording if Go still cannot address it;
  - anything else is an error at the call site (positions are the call's after `prepare`): not addressable (`addr(f())`, `5L.ref`, `addr(m["k"])`, a computed property), not stable (`addr(xs[i++])`, `addrAfter(xs[k]) { k = 0 }`, a `var` receiver a lambda reassigns), or the body also reads the parameter as a value with a `var` / field / element argument.
  `collapse`: an unread pure argument temporary that it removed skipped the next statement (`i++` after `removeAt`), which left `var _t1 int64 = 2` once `tmp0 = m` became unread; fixed (no golden or `gokt/` change from it in the cases run).
  Non-inline warning: `PointerEscapes.of(f)` (new) lists the `ptr` calls whose value is returned by `f`, stored by a field write / property setter, or assigned to a variable `f` does not declare (also through a local `val`, a block's value, an `if` / `when` branch); IrToGo `escapingParameter` warns on `ptr` of a regular parameter or the extension receiver of a non-inline function (lambdas included) in that set.
- Deviations: an inline function that reads the parameter as a value as well as taking `ptr` of it is accepted for a `val` / parameter argument (both are the caller's variable, as before for a `val`), an error for a `var`, field or element. The stability rule is conservative (Q770).
- Findings: Q770 (conservative stability rule, panic position of an out-of-range index), Q771 (`ptr(it)` of a call-site lambda parameter of `let` is `&` of the receiver copy; `5L.let { ptr(it) }` gives the generic message), Q772 (`Any_get_` emitted for an inline property whose uses were all inlined).
- Tests: goldens `ptr_inline_param` (stdout: `addr(xs[1])`, `xs[0].$`, `s.hits.$`, `addr(s.name)`, `addr(n)`, `n.$`, nested `addrOf(xs[i])`, array element, two `ptr`s of one parameter, a method's `addr(total)`, `addr(g.cells[1])` through a `val` field, `with(s) { addr(hits) }`, a callee lambda `let { ptr(it) }`, a `var` index in a loop, `scanInto(p)` value reads), `ptr_inline_param_errors` (diag, 9 errors at the call sites), `ptr_param_escape_warning` (`.warn`, 7 warnings incl. getter, local `val`, `if` branches, setter, captured variable; `bumped` gets none; `.out` shows the documented copy semantics).
- Docs: `docs/dialect.md` (Interop intrinsics: two bullets after the `ptr` rule), `CHANGELOG.md` (`## Unreleased` / Fixed). Docs site (`interop/pointers.mdx` pitfalls) left to the sentinel.
- Verification: `goldenTest -Pcase=` ptr_inline_param, ptr_inline_param_errors, ptr_param_escape_warning, ptr_deref, ptr_field_index, intrinsic, intrinsic_missing, intrinsic_template, json_dsl, sql_dsl, exec_dsl, fs_dsl, inline_vararg_fresh_spread, reified_zero_value, reified_zero_value_class, go_ptr_receiver_temp, interop_unsupported and 30 inline / scope / vararg / unused cases PASS (no `.go` changed); `:compiler:backend:test` PASS; `launcherSync` no diff in `gokt/`; `/tmp/dollar/p` repro prints `42 7 9` (`fmt.Sscan("42", &xs[1])`, `&s.Hits`, `&fixed`). Not run: full `goldenTest`, `build`, `check`, `e2eTest` (sentinel gate).
