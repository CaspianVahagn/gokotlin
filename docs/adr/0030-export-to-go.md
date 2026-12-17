# 0030 · Export to Go: the Go API of a gokotlin library, errors, stability, distribution

## Status

Accepted (owner 2026-12-03: every recommendation below, except #3, which is "an error only when exporting")

## Date

2026-12-03

## Context

Plan S6 (S6.1 to S6.9) says a Go application can import the Go that gokotlin generates, `go get` it without a Kotlin toolchain, and get a stable, idiomatic API. D22 says `public` is exported (capitalised), `internal` / `private` are unexported. Plan 3.2 says public overloads need `@GoName`. D17 says exceptions are panics, Go `error` returns convert "at the boundary (S4, S5, S6)". S6.6 waited for S7, which is now done (ADR-0029: `suspend fun f(a)` is `func F(ctx context.Context, a)`).

Parked questions that this ADR must answer: **Q55** (public overloads are mangled `Show_Int` / `Show_String`), **Q64** (`MutableList` in an exported signature is `*[]T`), **Q86** (member name clashes resolved by declaration order), **Q174** (a class cannot extend an open class / implement an interface with default bodies of another Kotlin package).

The point of this ADR: most of S6 is **already true by accident** (D22 export, `NewX`, enums, `suspend`, multi-package). What is missing is the **contract**: which names are promised, what is an error, how a change of the API is noticed, and how the Go is shipped. Spikes below show where the accident is not a contract.

### Research (what was run, 2026-12-03, nothing committed, all under `/tmp/p01`)

A library module (3 Kotlin packages' worth of constructs: interfaces with and without default bodies, sealed interface, data classes, an open class with a subclass, enum with member, `object`, generic class with a generic member, class with a private constructor and companion factory, defaults, overloads, `MutableList` / `List` / `Map` / `Set` parameters, nullable parameters, `suspend`, `fun interface`, exception class, extension, `vararg`, `Pair`, `Result`) was built with `gokt build` and a **separate Go module** (`go.mod` with `replace`, no Kotlin anywhere) imported it and ran `go test`.

| Spike | Result |
|---|---|
| Consumer calls everything above | Works with plain Go: `shapes.Eval(shapes.NewAdd(shapes.NewNum(1), shapes.NewNum(2)))`, `shapes.ColorRed.Next()`, `shapes.Registry.Hello()`, `shapes.Fetch(ctx, 4)`, `shapes.Box_map(b, f)`. A **Go type implements a Kotlin interface** (`Named`: `Name()`, `Greet()`) and is passed into Kotlin code: works because `Named` has no unexported marker. |
| Names as the consumer sees them | `ParseUser(s string, strict bool) int` (full signature only), `Show_Int` / `Show_String` (overloads, Q55), `String_shout` (extension), `Box_map` (generic member, a package function), `CounterCreate` (companion), `NewNum(v) *Num`, `NewAnimal(...) Animal` (interface), `NewDog(...) *Dog`, `ColorRed`, `ColorEntries`, `ColorValueOf`, `Registry` (var) of type `*RegistryType`. `Chars(c rune, l int64, b int8, u uint) int64`; `Pair() *rt.Pair[int, string]`; `Run(n) *rt.Result[int]`. |
| Name stability | A top-level `var counter` next to `class Counter` becomes **`Counter_2`** in the exported API, with only a *warning* (Q86): a public name that depends on declaration order. |
| `internal` | `internal fun hidden()` is **`Hidden()`**, exported, as soon as the project has more than one Kotlin package (S8-02 / Q174 rule): `internal` is not private to a Go consumer. |
| Properties | A final class: field `Num.V`, `Box.Item`, `Counter.N` (a `val` is a writable field for Go). Custom getter: method `Y()` / `SetY(v)`. Open class and interface: methods `Name()`, `Age()`, `SetAge(v)`. So `val x = 1` -> `val x get() = 1` flips field `X` into method `X()`: an API break that Kotlin does not see. |
| Errors | `ParseUser("")` **panics** with `*rt.IllegalArgumentExceptionBase` (a Go `error`, `errors.As(err, &rt.Throwable)` works). `rt.TryErr` / `rt.Try[T]` / `Try2` / `Try3` (S5, `rt/gocall.go`) already are the "recover wrapper" S6.4 asks for; `rt.Throwable` is an `error`. `@Throws(...)` does **not compile** today (`Unresolved reference 'Throws'`: `kotlin.Throws` is not declared in `stdlib/`). |
| Sealed | `Expr` has an unexported marker `isExpr()`: a Go type cannot implement it (`var _ shapes.Expr = bad{}` does not compile, as wanted); type switch `switch e := e.(type) { case *shapes.Num: ... }` works. |
| Open class from Go | `type Cat struct{ shapes.AnimalBase }; func (c *Cat) Sound() string` **compiles and satisfies `shapes.Animal`** (the marker `isAnimal` is promoted from the embedded base), but `c.Describe()` **nil-dereferences**: `AnimalBase.self` is unexported and `initAnimal` is unexported, so a Go subclass cannot be initialised (Q283). Silent trap, not a diagnostic. |
| Cross-package inheritance | A class of package `zoo` extending `shapes.Animal` or implementing `shapes.Named` (default body): `error: unsupported: ... of another Kotlin package` (S8-02 limit, Q174). |
| `@GoName` | **Already exists** as the annotation of binding stubs (`stdlib/src/gokotlin/GoName.kt`: `name`, `pkg`, `recv`, `error`, `asResult`, ... "user code does not write it"). The S6.2 `@GoName` of the plan would reuse the first parameter `name` (Q282). |
| Top-level `typealias` | `error: unsupported: declaration TypeAlias` (Q287): public APIs use them. |
| Determinism (S6.7) | `gokt build` twice, `diff -r gen gen1`: identical. Header `// Code generated by gokotlin. DO NOT EDIT.` is there. |
| Distribution (S6.9) | Output is `gen/<kotlin package path>/*.go`, import path **`<module>/gen/shapes`** (Q289); every file imports `github.com/CaspianVahagn/gokotlin/rt` (a consumer's `go.mod` needs `require ... rt` + the Go proxy; versions are lockstep, ADR-0022); every statement has `//line src/main/kotlin/shapes/Shapes.kt:14:1` with a **relative path that does not exist in a consumer's module** (Q288). `go vet` and `gofmt -l` of the generated library are clean. |
| Existing precedent | `tests/e2e/coroutine_fanout` has a Go test (`fanout_test.go`) that calls the Kotlin `fanout.Report()` inside the same module under `go test -race`; `E2eRunner` (`tests/runner`) builds each `tests/e2e/<name>` with `gokt` and runs `go test`. `tests/interop/` is empty (`.gitkeep`). There is **no** `api-dump` command and no `api.txt`. |

### What a Go consumer sees today, and what this ADR proposes to change

```mermaid
flowchart LR
  subgraph K["Kotlin library (src/main/kotlin)"]
    F["public fun / val / var"]
    C["class, data class, enum, object"]
    I["interface, sealed interface"]
    O["open / abstract class"]
    S["suspend fun"]
    T["@Throws fun (proposed)"]
  end
  subgraph G["generated Go (gen/pkg)"]
    GF["ParseUser(s, strict) int"]
    GC["NewX(...) *X  + methods / fields"]
    GI["interface X  (+ unexported marker if sealed)"]
    GO["interface Animal + AnimalBase"]
    GS["Fetch(ctx, n) int"]
    GT["ParseUser(s) (int, error)"]
  end
  subgraph U["Go consumer module (no JDK)"]
    A["imports pkg + rt; go test"]
  end
  F --> GF
  C --> GC
  I --> GI
  O --> GO
  S --> GS
  T --> GT
  GF --> A
  GC --> A
  GI --> A
  GO --> A
  GS --> A
  GT --> A
```

| Kotlin | Go the consumer sees | Status | Decision |
|---|---|---|---|
| `fun parseUser(s: String, strict: Boolean = false): Int` | `ParseUser(s string, strict bool) int` | today; only the full signature | #9 for variants |
| overloads `show(Int)`, `show(String)` | `Show_Int`, `Show_String` | today (Q55) | #3 |
| `@GoName("ParseUser") fun parse(..)` | `ParseUser` | proposed (S6.2) | #3, #4 |
| `@Throws(E::class) fun f(): T` | `F() (T, error)` | proposed (S6.4) | #5, #6 |
| `fun f(): T` that throws | `F() T` panics with an `rt.Throwable` (a Go `error`) | today, document | #5 |
| `suspend fun f(a)` | `F(ctx context.Context, a)` | today (ADR-0029), test it as export | #6 |
| `val x` / `var x` of a final class | field `X` | today | #7 |
| `val x` of an open class / interface | method `X()` (+ `SetX`) | today | #7 |
| `class P(...)`, `data class` | `NewP(...) *P`, fields, `Copy`, `Equals`, `HashCode`, `String` | today | |
| `class P private constructor` + `companion fun create()` | `newP` (unexported), `PCreate()` | today | #14 |
| `interface I` (no default bodies) | `interface I`, **implementable from Go** | today (spike) | |
| `interface I` with default bodies | `interface I` + unexported `i_greet(self I)` | today; Go implements all methods itself | #8 |
| `sealed interface E` | Go interface with unexported marker: closed, type switch works | today | |
| `enum class Color` | `type Color int`, `ColorRed`, `ColorEntries`, `ColorValueOf`, methods | today | |
| `object Registry` | `var Registry = newRegistry()` of type `*RegistryType` | today | |
| `open class Animal` | `interface Animal` + `AnimalBase`; `NewAnimal` | today; Go subclassing is a trap | #8 |
| `class Box<T>`, `fun <R> map` member | `Box[T any]`, package function `Box_map` | today | #14 |
| `fun String.shout()` | `String_shout(s)` | today | #14 |
| `List<T>` / `Map` / `Set` | `[]T` / `map[K]V` / `map[K]struct{}` | today | #15 |
| `MutableList<T>` | `*[]T` (Q64, ADR-0004) | today | #15 |
| `String?` / `Int?` | `*string` / `*int`; `List<T>?` is `[]T` (nil = null) | today | #15 |
| `internal` | **exported** in multi-package output | today (spike) | #2 |
| `protected` member | **exported** in multi-package output (P-328), `// protected` in `api.txt` | P-328 | #2 amendment |
| `Pair`, `Result`, `Throwable` in a signature | `*rt.Pair[A, B]`, `*rt.Result[T]`, `rt.Throwable` | today | #12 |

## Decision

This ADR proposes the following; **every row of "Open decisions (owner)" is open** and the sub-tickets say which of them they wait for. Parts that follow from the plan and need no owner choice are decided here.

### 1. The exported surface is what D22 says, plus a guard

The Go surface of a library is the set of Go identifiers that a Go consumer can name: exported top-level functions, variables, types, constructors, and exported methods and fields of those types. D22 stays. What is added is a **contract check** (section 5): the surface is written to `api.txt` and a change that is not intended fails the check. Which Kotlin declarations are in the surface is decision #1 and #2.

### 2. Names (S6.1, S6.2; Q55, Q86)

```mermaid
flowchart TD
  D["exported Go name of a Kotlin declaration"] --> N{"explicit name?"}
  N -- "@GoName(name)" --> X["that name (must be an exported Go identifier)"]
  N -- no --> A{"unique among the exported names of its Go package?"}
  A -- yes --> P["the D22 / 3.2 name (ParseUser)"]
  A -- "no (overload or clash: Show_Int, Counter_2)" --> E["policy of decision #3: error, or warning + frozen in api.txt"]
```

- A public overload set, or an exported name that the compiler had to disambiguate (`_Int`, `_2`), is reported with `.kt:line:col` and the fix ("add `@GoName`"), per decision #3.
- `@GoName` gets the meaning "this is the Go name" for user code (decision #4 says whether it is the existing annotation or a new one); the stub-only parameters stay for generated stubs and are rejected in user code.
- Parameter names are part of Go documentation but not of the Go type: renaming a Kotlin parameter is not an API break and is not recorded in `api.txt`.

### 3. Errors (S6.4) and cancellation

```mermaid
flowchart LR
  K["@Throws fun parseUser(s): Int"] --> B["body: func parseUser(s) int  (panics, Kotlin callers)"]
  B --> W["wrapper: func ParseUser(s) (int, error) { return rt.Try(...) }"]
  W --> GOC["Go consumer: v, err := ParseUser(s); errors.As(err, &th)"]
  K2["fun other(): Int  (no @Throws)"] --> P2["func Other() int: may panic, documented"]
```

- A function **without** `@Throws` panics with the `rt.Throwable` like any Kotlin function (D17, S6.4 "may panic, documented"); the consumer can wrap it with `rt.Try` / `rt.TryErr` today.
- A function **with** `@Throws` has a recover wrapper (`rt.Try`, `Try2`, `Try3`: they exist). The error is the Kotlin exception itself (an `rt.Throwable` is a Go `error`; `errors.Is` / `errors.As` / `Unwrap` reach the cause). Which Go name the wrapper takes, and what Kotlin callers in other packages call, is decision #5; `suspend` and `CancellationException` is decision #6.
- `kotlin.Throws` must be declared in `stdlib/` (spike: unresolved today). A `@Throws` function stays a normal panicking function for Kotlin callers in its own package.

### 4. Types (S6.5)

- Constructors: `NewX(...) *X` (final class) or `NewX(...) X` (interface, open class), as today; a `private` / `internal` constructor is `newX`. A companion factory is the package function `XCreate` (`<Class><Member>`, today), decision #14.
- Sealed interfaces keep the unexported marker (closed for Go, as in Kotlin). **Open interfaces stay implementable from Go**, including when they have default bodies (the Go type implements every method; a default function is optionally exported, decision #8).
- Enums, objects, data classes, generics: as today. A Go consumer compares data classes with `.Equals`, not `==` (pointers; document, Q291).
- Open / abstract classes: decision #8 (Go subclassing, Q174, the nil trap).

### 5. Stability: `gokt api-dump` (S6.8)

```mermaid
flowchart LR
  G["gen/**/*.go"] --> T["go/types (go/packages, bind module)"]
  T --> L["sorted lines: func ParseUser(s string, strict bool) int"]
  L --> A["api.txt (committed)"]
  A --> C{"gokt api-check: diff against the new dump"}
  C -- "only additions" --> OK["pass (additive)"]
  C -- "removal or change" --> F["fail, unless api.txt is updated in the same change"]
```

- `api.txt` is written from the **generated Go** with `go/types` (the `bind` module already depends on `golang.org/x/tools`): it lists exactly what a consumer can name, in a sorted deterministic form, one line per exported func / type / method / field / const / var, with the package path. It does not need the Kotlin compiler, so it also runs on a distributed module (S6.9). Decision #13.
- `gokt api-dump [--out api.txt]` writes it; `gokt api-check` (or `api-dump --check`) fails on a difference; an addition is reported but is only a failure with `--strict`. A field turning into a method (`X` -> `X()`) shows as a removal and an addition: the check catches the silent break of the spike.
- The methods that a struct gets from an embedded field (`Dog` embeds `AnimalBase`) are written on the struct like declared methods (amended by P-133, Q411): a base that loses a method changes the line of every class that embeds it.
- Entries that exist only because of Go's package boundary (`internal` in multi-package mode, `XBase` / `initX` of open classes after Q174 is lifted) are written to `api.txt` **marked** (`// internal`), so reviewers see them and the stability promise excludes them (decisions #2, #8).

### 6. Distribution (S6.9)

```mermaid
flowchart TD
  KS["Kotlin sources + go.mod"] -->|"gokt build (JDK)"| GEN["gen/ : generated Go"]
  GEN -->|"gokt export (proposed)"| DIST["self-contained Go module tree: go.mod, packages, api.txt"]
  DIST -->|"git commit + tag vX.Y.Z"| REPO["repository / tag"]
  REPO -->|"go get (no JDK, no Kotlin)"| CONS["consumer: imports pkg, requires rt vX"]
  CONS --> CT["go test ./..."]
```

- The generated Go is the artifact: committed and tagged. A consumer needs the Go toolchain and `github.com/CaspianVahagn/gokotlin/rt` at a version at least the one the library was generated with (lockstep versions, ADR-0022; `go.mod` of the library says it).
- Where the Go lives and which import path it has (`<module>/gen/shapes` today) is decision #10; the `//line` comments in a distributed module are decision #11; `rt` types in the signatures and the minimum `rt` / Go version are decision #12.
- Acceptance is a **pure Go module** `tests/interop/consumer` (committed generated Go of a small library, a consumer package, `go test ./...` in an environment without a JDK); the other S6 cases (`export_naming`, `export_defaults`, `export_errors`, `export_types`, `export_suspend`) are the same layout as `tests/e2e/<name>` (Kotlin library + Go test), run by the e2e runner with `--e2e tests/interop` (a Gradle task `interopTest`, created by P-37).

### 7. `suspend` (S6.6)

`suspend fun` is `F(ctx context.Context, ...)` already (ADR-0029 section 1). Export adds only tests and the cancellation rule of decision #6: the ticket P-42 proves that a Go caller can pass any `context.Context` (timeouts, cancel), that a `suspend` interface method can be implemented by a Go type (`Fetch(ctx, n)`), and that an exported function-typed parameter reads `func(ctx context.Context, ...)`.

## Decisions (owner 2026-12-03)

Decided 2026-12-03: the **Recommendation** column is the decision for #1, #2 and #4 to #15. **#3 differs:** a public overload or a disambiguated exported name (`Show_Int`, `Counter_2`) is a compile error with `.kt:line:col` **only when exporting** (`gokt export`, `gokt api-dump` / `api-check`, P-43 / P-44); a normal `gokt build` of an app keeps today's mangling (no `@GoName` friction where no Go consumer sees the name). The "C" objection in the row (the same module behaving differently) is answered by keying on the export command, not on `fun main`.

| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | What is exported: how do we choose the Go API surface? | A: every `public` declaration of a library package (D22, as today), no extra syntax. B: `public` plus an opt-in annotation `@GoExport` on a declaration or `@file:GoExport` / package. C: a list of exported packages in `gokt.yaml` (`export: [shapes, zoo]`), everything `public` in them. | **A + C-light:** keep D22 (A); the **contract is `api.txt`** (section 5), not an annotation. Reason: D22 and every golden already assume A; an opt-in annotation duplicates Kotlin's visibility, doubles the number of states to test and nobody has asked for it; `api.txt` makes the surface reviewable. Revisit B only if public-but-not-for-Go declarations appear. |
| 2 | What do we do with `internal` in multi-package output (Go has no module-internal visibility; today it is exported, `Hidden()`)? | A: keep exported (needed so other Kotlin packages can call it), mark `// internal` in `api.txt`, outside the stability promise, documented. B: unexported plus a generated exported shim only for Kotlin callers in other packages, hidden behind a name rule (`Internal_Hidden`). C: put every package of the library in one Go package (flatten) so `internal` is truly unexported. D: forbid cross-package use of `internal` (diagnostic). | **A:** it is the only one that costs nothing and loses nothing; Go's own answer for "visible to my sibling packages, not to outsiders" is the `internal/` directory, which would need a different layout (Kotlin packages named `internal` become `<dir>/internal/...`: a possible later refinement). Honest documentation + the `api.txt` mark; B/C change names or the package model (S8-02, ADR-0013), D breaks multi-package projects. |
| 3 | A public overload, or any exported name that the compiler had to disambiguate (`Show_Int`, `Counter_2`; Q55, Q86)? | A: **compile error** with `.kt:line:col` ("exported overload `show` needs `@GoName` on all but one / on each"), exactly plan S6.2. B: warning, keep the mangled name, freeze it in `api.txt`. C: error only in a library (a project without `fun main`), warning in a program. | **A for exported names only** (private / internal overloads keep the mangling, no churn in the goldens). Reason: a name like `Counter_2` that changes when someone adds a declaration is the opposite of a stable API; the check is cheap (the naming pass already knows it renamed). C is also acceptable, but the same module should not behave differently depending on whether it has a `main`. |
| 4 | Which annotation names an exported Go name? | A: reuse `gokotlin.GoName` (its first parameter is `name`: `@GoName("ParseUser")`), reject the stub-only parameters in user code with a diagnostic. B: a new `@GoExportName("ParseUser")`; `GoName` stays stub-only. | **A:** the plan (S6.2, 3.2) already says `@GoName` and users have no reason to meet two annotations; spike: all other parameters have defaults, so `@GoName("X")` is already valid source. Risk: a user can put `pkg = ...`: one diagnostic. B only if the IDE plugin / stub generator needs the two kept apart. |
| 5 | How does `@Throws` look in Go (S6.4), and how do Kotlin callers in other packages reach the panicking body? | A: the **exported name is the `(T, error)` wrapper** (`ParseUser(s) (int, error)`); the panicking body is the unexported `parseUser` (same package); Kotlin callers in another package call the wrapper and re-panic the same error object (`rt.Rethrow(err)`, stack of the origin is kept). B: the exported name keeps panicking, the wrapper has a suffix (`ParseUserE`): two public names per function. C: no wrapper; document `rt.Try(func() T { return pkg.F() })` for Go callers. D: `@Throws` only on top-level and final-class functions (no interface / open / abstract members) in the first version, in any option. | **A with D:** Go callers read `v, err := ParseUser(s)`, which is what "idiomatic" means; one public name per function. The cross-package re-panic costs a few lines of generated code in rare cases (only for calls of `@Throws` functions from another Kotlin package). Reason against C: the consumer then needs to know about `rt`. Open / interface members: an override cannot add a result, so first version = diagnostic. |
| 6 | Cancellation and `suspend` at the export boundary (S6.6): what error does a wrapper return when the coroutine is cancelled or times out, and are `suspend` functions allowed without `@Throws`? | A: a `@Throws suspend fun` wrapper maps `CancellationException` to `ctx.Err()` (`context.Canceled`, `context.DeadlineExceeded`) so `errors.Is(err, context.Canceled)` works; other exceptions as in #5; `suspend` without `@Throws` panics as a normal function. B: return the `CancellationException` itself as the error (it unwraps to the context error through its cause). C: `suspend` functions are not allowed in the export without `@Throws` (diagnostic), to push every blocking function to an error result. | **A:** a Go caller already thinks in `ctx.Err()`; `net/http` and `database/sql` do the same. B is a close second and cheaper (no mapping). C is too strict for a library of `Unit` helpers and goes beyond "blocking function = `func(ctx, ...)`". |
| 7 | Properties in the Go API (S6.1): fields or accessors? Today: field `X` for a property of a final class (also a `val`, which Go can overwrite), methods for open classes / interfaces / custom accessors. | A: keep (plan S6.1 text: "exported fields, or `Name()` / `SetName()` when custom"), document that a `val` field must not be written, and let `api.txt` catch the field-to-method flip. B: always methods (`Name()`, `SetName(v)`), also for final classes. C: `val` -> method `Name()`, `var` -> field. | **A:** it is the generated shape of every golden and of `encoding/json` struct tags (P-20 needs real fields); B rewrites all of codegen and makes the Go struct unusable with `json` / `yaml`, C splits a class into two styles. The flip risk is exactly what `api.txt` is for. Cost: a Go consumer *can* mutate a Kotlin `val` (a documented foot-gun, same as an unexported-field-less Go struct). |
| 8 | Open / abstract classes and interfaces with default bodies: may Go (and other Kotlin packages) extend them (Q174, Q283)? | A: lift Q174 for other **Kotlin** packages by exporting the pieces in multi-package mode (`AnimalBase` is already exported; export `initAnimal` as `InitAnimal`, the self field setter, and the default functions `Named_Greet(self)`), listed as "protected" in `api.txt`; Go subclassing is **possible but not promised** (documented unsupported, outside the stability promise). B: A, and Go subclassing is a supported feature (documented recipe: embed `XBase`, call `InitX(&c.XBase, c, args...)`, tested by `export_types`). C: no extension across Go package boundaries at all; make the nil trap a compile-time error by not letting a Go type satisfy the interface (a second unexported marker on the base struct only), keep Q174 as it is. | **A:** other Kotlin packages need the pieces anyway (that is Q174, the multi-package limit that blocks real libraries); making them reachable is the same work as making the trap not a trap. Declaring a Go-subclass API supported (B) freezes ADR-0002's layout (`self`, `initX`) into the public contract. Whatever is chosen, the **silent nil dereference of the spike must go** (A: `InitX` sets `self`; the `Describe` of an uninitialised base panics with a message, not a nil dereference). |
| 9 | Default parameters in the API (S6.3): the exported function has only the full signature today. | A: `@GoOverloads` on a function generates one variant per trailing-default prefix, named `<Name>` (full) and `<Name>` + parameter count (`ParseUser1`) ; without it only the full signature. B: an options pattern: `ParseUser(s string, opts ...ParseUserOption)` with `WithStrict(true)`. C: only the full signature, always (no annotation). | **A**, as plan S6.3 says: deterministic, no hidden API (an unannotated function does not grow variants when someone adds a default), no new vocabulary for Go users. Variants are checked for clashes by decision #3. B is more idiomatic Go but generates a type and constructor functions per function; keep it as a later `@GoOptions`. |
| 10 | Where does the generated Go of a library live, and what import path does a consumer write? Today `gen/<pkg>`, import `<module>/gen/shapes`, rewritten as a whole by `gokt build`. | A: keep `gen/`; the library repository commits `gen/` and consumers import `.../gen/shapes`. B: a new command `gokt export --out <dir>` writes a **self-contained Go module tree** (`go.mod` with the rt requirement, packages at `<module>/<pkg>` without `gen/`, no `cmd/`, `api.txt`) that can be a separate directory, branch or repository and be tagged. C: make the output directory configurable in `gokt.yaml` (`out: .`), shared with P-03. | **B** (A stays the default of `gokt build`): `gen/` in an import path is noise that would then be part of every consumer's source forever, and `gokt build` wiping the directory is incompatible with "commit the generated Go next to hand-written Go". B is a small, separate command that reuses the output writer and does not touch the build / debug flow. Needs coordination with the `gokt.yaml` design of P-03. |
| 11 | `//line` comments in distributed Go (every statement has `//line src/main/kotlin/...`, a path that does not exist in the consumer's module). | A: keep: stack traces of an exception that escapes a consumer's call show the Kotlin lines; the paths are only labels. B: `gokt export --no-line` (default for export): no directives, the Go reads like hand-written Go, stack traces show Go lines. C: keep them but rewrite the path to module-relative `<module>/src/...` or a URL. | **A by default, B as a flag** (`--no-line`): in `gen/` the lines are the debugging story (S0-07); for a distributed library the Kotlin source is usually public too, and a consumer's bug report with `Shapes.kt:14` is gold. Both are one switch in the printer. C solves nothing Go tools care about. |
| 12 | Public signatures mention `rt` types (`*rt.Pair`, `*rt.Result`, `rt.Throwable`, `*rt.Job`, `*rt.Scope`) and, when the library uses Go packages, their types (`*http.Request`). | A: accept: they are part of the API, `rt` is versioned in lockstep (ADR-0022) and `api.txt` records which `rt` types appear; `go.mod` of the library requires `rt` at the generating version; document the minimum Go (`go 1.27`). B: wrap them in own types at the boundary (a library-local `Pair`). C: diagnostic: no `rt` types in a public signature. | **A:** wrapping costs per-function adapters and breaks the "no hidden code" rule; C would forbid `Pair` / `Result` / `Job`, i.e. the Kotlin that people write. A consumer already needs `rt` because `Throwable` is an `error` it can `errors.As`. The cost: an `rt` major change is an API change of every library (ADR-0022 lockstep makes that visible). |
| 13 | What produces `api.txt` and what is checked? | A: a Go tool over the generated `.go` (`go/packages` + `go/types`, in the `bind` module next to `gokt-bind`): the real Go surface, no Kotlin compiler needed. B: from the Kotlin IR (binary-compatibility-validator style): Kotlin signatures mapped to Go. C: `go doc -all` / `apidiff` (`golang.org/x/exp/apidiff`) on the generated module. | **A:** a Go consumer's contract is the Go surface (fields, methods, `rt` types, `_2` names), the tool also verifies a downloaded distribution (S6.9) and `bind` already pulls `x/tools`. B misses everything Go-specific (the field/method flip, mangled names). C (`apidiff`) is a good second opinion for "is this change compatible" and may be added to the check later; it is not a text file a reviewer reads. |
| 14 | Names of extension functions, generic members and companion members in an exported API: `String_shout`, `Box_map` (a method on a generic class is a package function, ADR-0003), `CounterCreate`. | A: keep (plan 3.2: `<Receiver>_<name>`; companion `<Class><Member>`); `@GoName` renames any. B: in exported position, PascalCase the member part (`String_Shout`, `Box_Map`). C: methods for generic members (impossible in Go: methods cannot have type parameters). | **A:** no churn in goldens, the rule is documented (dialect.md), `@GoName` is the escape hatch; the lower-case tail (`Box_map`) is ugly but not wrong. B is a pure rename and may follow after the first library has shipped (it would then be an API change). |
| 15 | `MutableList`, `List`, nullable values in exported signatures (Q64, Q292): `MutableList<T>` is `*[]T`, `List<T>` `[]T` (nil = empty or null), `Int?` `*int`. | A: keep (ADR-0004, ADR-0019), document the table, `export_types` tests every shape from Go. B: a diagnostic for `MutableList` in exported signatures (only `List`, the Kotlin author returns copies). C: an `rt.MutableList[T]` struct with methods in exported signatures. | **A:** the representation is the Go idiom for "callee may append" (`func Total(xs *[]int)`); B forbids a legitimate API (a Go consumer's slice grows when Kotlin appends: `Total(&xs)` worked in the spike), C is the rejected ADR-0004 option and a rewrite. The accepted costs (a `List` view is a snapshot, nil slice = empty list = null `List?`) go into the dialect chapter. |

## Consequences

- S6 splits into P-37 to P-44 (see `tickets/tbd/P-01-export-to-go.md`); every sub-ticket has a golden or an interop case that fails without it.
- `docs/dialect.md` gets an "Export to Go" chapter (what the consumer sees, naming, `@GoName`, `@Throws`, api.txt) in the tickets that change behaviour; the "naming" section's sentence "an exported API with overloads will need `@GoName`" becomes a rule.
- `stdlib/` gains `kotlin.Throws` and, for decision #9, `gokotlin.GoOverloads`; `rt/` gains small helpers (`Rethrow`, a cancellation mapper) if decisions #5, #6 say so.
- `gokt` gains `api-dump`, `api-check`, and (decision #10) `export`; this touches the CLI design of P-03.
- A few current behaviours become reported errors (exported overload without `@GoName`, `Counter_2`); existing goldens have no public overloads in library position, the e2e programs have `main`, and the check can be limited to names that actually clash, so churn is expected to be small (the sub-ticket measures it).

## Alternatives rejected

- **A separate "export mode" with different code generation** (own structs, wrappers for everything): doubles the code generator, hides what the Kotlin side runs; the export is the normal output plus a contract and a few wrappers.
- **Panic-only API, `rt.Try` for consumers**: simplest, but then "idiomatic Go API" (S6.4) is false for the common case; kept as the behaviour of unannotated functions.
- **Generating an `error` result for every public function**: changes every signature and call, and Kotlin callers pay for exceptions they do not need.
- **Vendoring `rt` into each library**: breaks `rt` type identity between libraries (`*rt.Pair` of lib A passed to lib B), see decision #12.

## Amendment (P-139, 2026-12-08): `@Throws` on generic functions, cancellation of the body as context errors

- **#5 (generic).** A generic top-level function and a member of a generic final class have the `(T, error)` wrapper. The wrapper repeats the type parameter list of the body (`func First[T any](xs []T) (T, error)`, `func (b *Box[T]) Get() (T, error)`) and passes the type parameters on to the body (`return rt.Try(func() T { return first[T](xs) })`). A Kotlin caller from another package calls the wrapper with its type arguments (`rt.Must(core.First[int](xs))`). Still an error: a member function with type parameters of its own (it is a Go function, Go methods have none), `inline`, interface / open / abstract members, overrides.
- **#6 (cancellation of the body, Q416).** A `CancellationException` that a `@Throws suspend` body raises while the `ctx` of the caller is still live (`withTimeout` inside the body, a cancelled inner job, a thrown `CancellationException`) is no longer the bare exception: the error is an `rt` type that is the exception for `errors.As` / `errors.Unwrap` (its `Unwrap` is the exception, so the stack and the cause chain stay) and the context error for `errors.Is`: `context.DeadlineExceeded` for a `TimeoutCancellationException`, `context.Canceled` for any other `CancellationException`. The cancellation of the caller's `ctx` stays `ctx.Err()` itself. A Kotlin caller from another package (`rt.MustCtx`) gets the original exception thrown again, not a `GoError`.
- Covered by the golden `export_throws_generic` and the interop cases `export_errors` (generic wrappers, with a Kotlin caller of another package) and `export_suspend` (`errors.Is(err, context.DeadlineExceeded)` for `withTimeout`, `context.Canceled` for a thrown `CancellationException`, a generic suspend wrapper).

## Amendment (P-328, 2026-12-15): `protected` members in multi-package output

- **#2 extended to `protected` (goktmark MK-11).** A subclass in another Kotlin package calls and overrides the `protected` members of its base (`html.Config` extends `renderer.Config` and calls its protected copy function). Go lets another package refer to an exported name only, so in multi-package output a `protected` member (function, property accessor, field) is exported like an `internal` one: `protected open fun label()` is `Label()`, `protected var name` is `Name()` / `SetName(v)`. It is listed in `api.txt` as `// protected`, outside the stability promise like the other protected pieces (#8). A `protected` constructor stays `newX`: a subclass of another package runs its base through `InitX` (#8), and nothing else may construct it. Single-package output is unchanged (`label()`).
- Rejected: keeping `protected` unexported and reporting a cross-package use. It would forbid the ordinary Kotlin shape of an extensible base class in a library (the reason the open-class pieces are exported at all), and the subclass's override of an unexported method of another package would silently not override (Go method sets of unexported names are per package).
- Covered by the golden `protected_cross_package` (a call, a property write, an override with `super`, a same-package subclass) and `ExportNamingTest` (the `// protected` marks; the constructor is not one).

## Amendment (P-354, 2026-12-17): open interfaces have an exported marker method

- **#4 (types), "open interfaces stay implementable from Go", with one more method.** Every Kotlin interface now has an empty marker method that its implementers have: `IsNamed_()` for an exported interface (`isNamed()` for an unexported one; a sealed interface keeps its unexported `isExpr()`). Kotlin's `is` / `as` / `as?` / `when (x) { is Named -> }` are type assertions, and Go's assertion is structural: without the marker every type with the Go methods of `Named` was a `Named` (another class with the same members, a Go value such as `*strings.Builder` for `interface S : fmt.Stringer`, an implementer of `BufWriter` for `interface Deep : BufWriter`; Q834, silently wrong). A Go type that implements a Kotlin interface therefore declares the marker too, `func (g goNamed) IsNamed_() {}` (a compile error where Go converts it to `Named` without it, not a silent change); `HandlerFunc` of a `fun interface` has it. `api.txt` lists the marker as an `imethod`, so a library's dump changes once (`gokt api-dump`).
- Why exported: an implementer in another Go package (a Kotlin package of the project or a dependency, a Go type) must be able to declare it, and Go method names that are not exported are scoped to the package. The trailing `_` keeps it apart from the getter `IsNamed()` of a property `isNamed`.
- Rejected: (a) a marker only for interfaces whose method set is that of another type (no members of their own, all members Go methods): unsound, because any class that merely has `label()` satisfies `interface Named { fun label(): String }`, and Go values are open-ended (`*os.File` has `Name() string`). (b) A whole-program check of the types that could satisfy the interface: undecidable for Go values that reach an `Any`, and a library cannot see its consumers. (c) The marker on the implementers only, with the test asserting `interface{ Named; IsNamed_() }`: keeps Go implementers compiling without the marker, but then their `is Named` is silently `false` and every test reads worse.
- Known limit: two exported interfaces of the same Go name in different Go packages have the same marker name, so a type with the methods of both is an instance of both (Q861).
- Covered by the golden `iface_nominal_type_tests` and the interop cases `export_types`, `export_inherit`, `export_naming`, `export_suspend` (their Go implementers declare the marker).
