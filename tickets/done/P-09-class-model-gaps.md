# P-09 · Class model gaps (phase 1: the features a program hits first)

| Field | Value |
|---|---|
| Stage / WP | S3 (plan), post-POC; refined 2026-12-02 |
| Depends on | R-01, P-16 (same files: ClassCodegen, GoNames) |
| Route | scout |
| Spec | docs/open-questions.md Q13 Q85 Q87 Q89 Q92 Q93 Q94 Q107 Q116; docs/adr/0002-inheritance-lowering.md; docs/dialect.md "Enums", "Classes", "Objects" |

## Goal
Enum entries with bodies, SAM conversion to `fun interface`, checked `lateinit`, lazily initialised companions, and a default `toString`/`hashCode` compile to correct Go instead of being reported unsupported.

## Scope
- in: Q13/Q89 enum entries with a body and abstract enum members (`ADD { override fun apply(...) }`), an enum `init { }` block / secondary constructor
- in: Q87 SAM conversion of a lambda to a Kotlin `fun interface` (`Check { it > 0 }`, and passing a lambda where the `fun interface` is expected)
- in: Q85 `lateinit var` read before the first write throws `UninitializedPropertyAccessException`; `::x.isInitialized`
- in: Q92 a companion `val` with a non-constant initialiser runs on first use of the companion (as Kotlin's class init), not at Go package init; Q93 an object initialiser that reads its own object: a `.kt:line:col` diagnostic instead of a deadlock
- in: Q107 default `toString()` (`ClassName@<hex>`) and `hashCode()` (identity) of a class without an override
- in: Q116 members of an exception subclass named `Kind`, `Message`, `Cause`, `Stack`, `Unwrap`, `Error`, `String` get a renamed Go name (reserved in `GoNaming`), no Go compile error
- in: Q94 check whether it is obsolete after P-16; if not, report the object at the use site
- out: generics representation (Q47 Q88 Q112 Q113 Q115 Q124 Q128) -> P-17

## Acceptance criteria
- [x] golden cases: `enum_entry_bodies` (abstract member, overriding entries, `when`, `values()`), `enum_init`, `fun_interface_sam`, `lateinit_check` (throws, `isInitialized`, caught in `try`), `companion_lazy_init` (output order matches Kotlin/JVM), `default_tostring` (stable part of the output only; the hash is not in `.out` verbatim), `exception_member_names`
- [x] `*_unsupported` goldens updated: rejections that are now supported are removed or replaced by what stays unsupported; Q93 has a diagnostic case
- [x] existing golden `.go` byte-identical except where a now-supported construct changes output (named in the completion note)
- [x] Q13 Q85 Q87 Q89 Q92 Q93 Q94 Q107 Q116 dispositioned; `docs/dialect.md` updated; Definition of Done (CLAUDE.md) satisfied

## Notes
- Each enum entry with a body becomes its own Go type implementing the enum's interface (ADR-0002 style); decide with an ADR if the enum representation changes (next free ADR number at the time).
- `fun interface`: a generated func type with the one method (`type checkFunc func(int) bool; func (f checkFunc) Check(x int) bool { return f(x) }`), as Q87 suggests.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: (1) Q13/Q89 enum entry bodies and abstract / interface members: the enum stays an `int`, a member that an entry overrides switches on the entry and calls the entry's package function (`opAddApply(o Op, ...)`), entry bodies may declare functions and override properties; enum `init` blocks and secondary constructors run in a Go `func init()` per entry (`ClassCodegen.declareEnum`, `GoNames.enumEntriesOf`, `ExpressionToStatementLowering` now lowers entry classes). (2) Q87 `fun interface` SAM conversion: `type checkFunc func(...)` + one method, conversion `checkFunc(func ...)` (`ClassCodegen.samFuncDecls`/`samConversion`, `IrToGo.typeOperator`). (3) Q85 member `lateinit`: field `x_`, checked getter `X()`, setter `SetX`, nil test for final program classes else flag field `xSet`, `::x.isInitialized` (`stdlib/src/kotlin/Lateinit.kt`, `ClassCodegen.isInitializedCall`), `UninitializedPropertyAccessException` + `rt.LateinitFailed` (rt, stdlib, `TypeMapper.EXCEPTIONS`). (4) Q92 lazy companions through `rt.ClassInit` (`rt/classinit.go`; `GoNames.isLazyCompanion`, `ClassCodegen.declareCompanion`); Q93 diagnostic for an object whose lazy initialiser reads itself. (5) Q107 default `toString` / `hashCode` = `rt.ToString` / `rt.HashCode` (templates and `println` too). (6) Q116 reserved exception member names (`Kind_`). (7) Q94 obsolete after P-16, dispositioned.
- Deviations from ticket/spec (+ ADR link): ADR-0017. Enum `init` code runs at program start, not at first use (Q191). Companion initialisers are lazy only when they run the program's own code or `println` (heuristic, Q192); everything else stays an eager package variable. `AddSuppressed` and `Suppressed` are reserved too (rt promotes them). A top-level `lateinit` is reported (Q193); P-21 holds what remains.
- Findings / open questions added to docs/open-questions.md: Q191 Q192 Q193 Q194; Q13 Q85 Q87 Q89 Q92 Q93 Q94 Q107 Q116 dispositioned. New ticket P-21.
- Existing golden `.go` changed: `tests/golden/classes_ctor/classes_ctor.go` (its `lateinit var tag` is now `tag_` + `tagSet` + `Tag()` / `SetTag`). Updated `*_unsupported`: `classes_unsupported` (default toString / hashCode are supported now, the inner class stays), `enums_unsupported` (entry property and entry `init` stay unsupported), `interfaces_unsupported` (a SAM target with a default member stays unsupported). `CallLoweringTest` (a nullable class in a template now prints through `rt.ToString`).
- New golden cases: `enum_entry_bodies`, `enum_init`, `fun_interface_sam`, `lateinit_check`, `lateinit_unsupported`, `companion_lazy_init`, `default_tostring`, `exception_member_names`, `object_self_init` (Q93 diagnostic).
- Verification: `mise exec -- ./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache` (see scout report); `(cd rt && go vet ./... && go test -race ./...)`, `(cd bind && go vet ./... && go test ./...)`.
