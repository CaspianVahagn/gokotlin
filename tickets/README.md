# Tickets: gokt 0.1.0 POC (M0–M3)

Workflow: open tickets live in `tickets/tbd/`. When done, append a **Completion note** (see `TEMPLATE.md`), move the file to `tickets/done/` and tick it here.
Parked or not to be done now (owner, 2026-12-19): `tickets/revisit_refine/`, marked `[-]` here; they are not picked as next tickets until the owner moves them back to `tickets/tbd/`.
Order = index order, respecting `Depends on`. Route is a hint for the implementation-sentinel (`drone` small · `scout` large/core · `research` spike, produces ADR/notes).
Findings and open questions go to `docs/open-questions.md`; they do not block a ticket.

## Release plan (triage of 2026-12-29, asked for by the owner)

Goal of the owner: 0.22.0-alpha brings Kotlin 2.5, the releases after it are bugfix releases, 0.22.x-alpha. New features and breaking changes wait for 0.23.0-alpha.

| Release | Tickets |
|---|---|
| **0.22.0-alpha** (Kotlin 2.5) | what is merged, P-816, P-817; P-810 only if it is ready when these two are, else 0.23.0. No other ticket is started before the release |
| **0.22.1-alpha** (silently wrong, hangs, changed files) | P-814, P-819, P-787, P-809, P-797 (finds old bugs in batches); also ready: P-823, P-821, P-822, P-812 |
| **0.22.2-alpha** (order agreed with the owner, 2026-12-29) | P-829, P-832, P-830, P-815, P-831, P-833, P-834, P-792, P-840, P-841, P-842, P-845, P-846 (proposed 2026-12-30); also P-826, P-827, P-820 when they are ready |
| **0.22.3-alpha** (the name gokt in the program and the IntelliJ plugin, the new texts and logo, two silently wrong results) | P-850, P-847, P-848 |
| **0.22.4-alpha and later** (rare cases, messages, docs, cleanup) | P-861, P-854, P-855, P-856, P-853, P-825, P-835, P-836, P-818, P-800, P-805, P-798, P-791, P-838, P-851, P-843, P-844, P-849 |
| **0.22.5-alpha** (proposed 2026-12-30: one rare silently wrong result, internal errors, messages) | P-864, P-867, P-857, P-858, P-859, P-860, P-862, P-865, P-868, P-873 |
| **0.22.6-alpha** (proposed 2026-12-31: findings of 0.22.5, rare silently wrong results, internal errors, messages) | P-869, P-870, P-871, P-872, P-874, P-875 |
| **0.22.7-alpha** (proposed 2027-01-01: findings of 0.22.6) | P-880, P-884, P-882, P-879, P-877, P-878, P-876 |
| **0.22.8-alpha** (proposed 2027-01-01) | P-886, P-885 |
| **0.22.9-alpha** (proposed 2027-01-02: findings of 0.22.8) | P-887, P-891 |
| **0.22.10-alpha** (proposed 2027-01-02: findings of 0.22.9) | P-895, P-894, P-892, P-893 |
| alongside 0.23.0-alpha, starts after the release of 0.22.9 (owner, 2027-01-02) | P-852 (spike: gokt as a native image); blocks no release |
| **0.23.0-alpha** (features, in this order) | P-802, P-804, P-803, P-890, P-883, P-863, P-866, P-793, P-795, P-839 (measure first) |
| **0.24.0-alpha** (native compiler, last planned breaking change) | gokt as a native binary, if P-852 recommends it (ticket after the spike); P-796 (owner decides) |
| **after 0.24.0-alpha**: extended testing, the last stage of the alpha (owner, 2027-01-02) | more features; a library for server-side rendering with Alpine.js; two new showcase projects of a kind gokt has not been used for, to find bugs. Tickets are written when this stage is planned; bugs found go to bugfix releases |
| beta | after the extended testing: no known silently wrong result, exported Go API stable; then S8-16 (Maven Central) when the owner ends the alpha |
| leaving the beta (owner, 2027-01-02) | only after some adoption and reports from third parties; public text: `ROADMAP.md`, keep it in step with this table |

A bug found from now on joins 0.22.0 only if that release caused it (compare with 0.21.0-alpha); every other one gets a ticket for 0.22.x.

## S0 · Pipeline (M0) — blocks everything
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | S0-00 | Toolchain prerequisites + Gradle wrapper | — | drone |
| [x] | S0-01 | Spike: frontend configuration + custom stdlib, ADR-0001 | S0-00 | research |
| [x] | S0-02 | frontend-bridge: sources → IrModuleFragment, `irDump` | S0-01 | scout |
| [x] | S0-03 | Minimal gokt stdlib (builtins) + build wiring | S0-01 | scout |
| [x] | S0-04 | Go AST model + printer + gofmt pass | S0-00 | scout |
| [x] | S0-05 | Codegen skeleton: hello + fib | S0-02, S0-03, S0-04 | scout |
| [x] | S0-06 | Golden test runner (`goldenTest`) | S0-05 | scout |
| [x] | S0-07 | `//line` source mapping + Delve debug tests | S0-05, S0-06 | scout |
| [x] | S0-08 | `docs/dialect.md` skeleton + ADR template | — | drone |
| [x] | S0-09 | Spike: `Int` = 64-bit vs frontend constant folding | S0-05 | research |
| [x] | S0-09a | Bridge: 64-bit re-evaluation of Int constants | S0-05, S0-09 | scout |
| [x] | S0-09b | Guard: error on Int constants that overflow 32 bits | S0-05, S0-09 | drone |
| [x] | S0-09c | Policy: no IR const evaluation; IrConst Int payload width | S0-09 | drone |
| [x] | S0-09d | Stdlib: Int/Long MIN/MAX_VALUE, Char.code as intrinsics | S0-09, S1-01 | drone |

## S1 · Core language (M1)
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | S1-01 | Primitive types, operators, conversions | S0-06 | drone |
| [x] | S1-02 | `if`/`when`/block as expressions → statements + temporaries | S0-06 | scout |
| [x] | S1-03 | `when` → switch / if-chain / type switch skeleton | S1-02 | drone |
| [x] | S1-04 | Loops, ranges, `repeat`, labeled break/continue | S1-01 | scout |
| [x] | S1-05 | String templates | S1-01 | drone |
| [x] | S1-06 | Default & named args, `vararg` | S0-06 | drone |
| [x] | S1-07 | Local functions, lambdas, closures, function types | S1-02 | scout |
| [x] | S1-08 | Labeled returns in non-inline lambdas | S1-07 | drone |
| [x] | S1-09 | Top-level properties, `const val` | S0-06 | drone |
| [x] | S1-10 | Naming: keyword escaping, export case, overload mangling | S0-06 | drone |
| [x] | S1-11 | Unused locals compile in Go (`_ = x`) | S1-02 | drone |

## S2 · Inline stdlib (M1)
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | S2-01 | IR inliner integration (`inline`, `reified`, `crossinline`, `noinline`) | S1-07 | scout |
| [x] | S2-02 | Scope functions | S2-01 | drone |
| [x] | S2-03 | Collections core (List/Map/Set) + ADR on `MutableList` representation | S2-01, S1-04 | scout |
| [x] | S2-04 | Collection transforms (map, filter, flatMap, groupBy, …) | S2-03 | drone |
| [x] | S2-05 | Collection aggregates (fold, any, first, joinToString, sum, …) | S2-03 | drone |
| [x] | S2-06 | `@GoIntrinsic` mechanism | S2-01 | scout |
| [x] | S2-07 | Strings API | S2-06, S2-03 | drone |
| [x] | S2-08 | `Pair`, `Triple`, `to`, destructuring | S3-02 | drone |
| [x] | S2-09 | Preconditions: `require`, `check`, `error`, `TODO` | S4-02 | drone |
| [x] | S2-10 | `kotlin.math` → Go `math` | S2-06 | drone |

## S3 · Type system (M2)
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | S3-01 | Final classes: constructors, `init`, properties, accessors | S1-10 | scout |
| [x] | S3-02 | Data classes | S3-01, S3-12 | drone |
| [x] | S3-03 | `object`, `companion object` | S3-01 | drone |
| [x] | S3-04 | Enum classes | S3-01, S1-03 | scout |
| [x] | S3-05 | Interfaces + default methods | S3-01 | scout |
| [x] | S3-06 | Inheritance (`open`/`abstract`/`override`/`super`) + ADR-0002 | S3-05 | scout |
| [x] | S3-07 | Sealed classes/interfaces + exhaustive `when` | S3-06, S3-08 | drone |
| [x] | S3-08 | `is`/`!is`/`as`/`as?`, smart casts | S3-05 | drone |
| [x] | S3-09 | Null safety: `?.`, `?:`, `!!`, nullable primitives | S3-01 | scout |
| [x] | S3-10 | Extension functions & properties | S3-01 | drone |
| [x] | S3-11 | Operator overloading | S3-01 | drone |
| [x] | S3-12 | Equality, `hashCode`, `toString` (D20) | S3-01 | drone |
| [x] | S3-13 | Generics + ADR-0003 | S3-05 | scout |
| [x] | S3-14 | `value class` | S3-01 | drone |
| [x] | S3-15 | Lambdas with receiver / type-safe builders | S3-01, S2-01 | drone |
| [x] | S3-16 | Interface delegation `by`, `lazy` | S3-05 | drone |
| [x] | S3-17 | Anonymous objects `object : Iface { ... }` (local struct + instance) | S3-03, S3-05 | drone |
| [x] | S3-18 | Member extensions in open classes, interfaces, enums; extension properties in classes | S3-10, S3-06 | scout |
| [x] | S3-19 | Library supertypes: `Iterator`, `Iterable` of user classes (S3-11 follow-up) | S3-11 | drone |
| [x] | S3-20 | Equality follow-ups: `hashCode` of `Any`, enum `toString`, float bits (S3-12 follow-up) | S3-12 | drone |
| [x] | S3-21 | Type tests of final-class operands fold to constants (S3-07 / S3-08 follow-up) | S3-08 | drone |
| [x] | S3-22 | Generic open, abstract and sealed classes (S3-13 follow-up) | S3-13, S3-06 | scout |
| [x] | S3-23 | Generic user code over the stdlib's inline functions (S3-13 follow-up) | S3-13, S2-03 | scout |
| [x] | S3-24 | Delegation follow-ups: top-level `by lazy`, lazy modes (S3-16 follow-up) | S3-16, S1-09 | drone |
| [x] | S3-25 | Data class `Double` / `Float` equality follows Kotlin's `compareTo` (S3-02 follow-up, Q117) | S3-02 | drone |
| [x] | S3-26 | Anonymous objects follow-ups: captured `var`, `this`, local functions, superclasses (S3-17 follow-up, Q123) | S3-17 | scout |
| [x] | S3-27 | `Pair` / `Triple` follow-ups: variance, type tests, literal destructuring (S2-08 follow-up) | S2-08 | drone |
| [x] | S3-28 | Stdlib enum classes, `lazy(mode, init)` with `LazyThreadSafetyMode` (S3-24 follow-up, Q122; closes S3-24) | S3-04 | drone |
| [x] | S3-29 | Anonymous objects reading `this` of an enclosing open class (S3-26 follow-up, Q123) | S3-26 | drone |

## S4 · Exceptions (M2)
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | S4-01 | `rt.Throwable` + stdlib exception hierarchy | S3-06 | scout |
| [x] | S4-02 | `throw`, `try`/`catch`/`finally` (statement + expression) | S4-01, S1-02 | scout |
| [x] | S4-03 | Go runtime panics → Kotlin exceptions | S4-02 | drone |
| [x] | S4-04 | `use {}` | S4-02 | drone |
| [x] | S4-05 | `Result<T>`, `runCatching` | S4-02, S3-13 | drone |
| [x] | S4-06 | Exception stack traces at `.kt` lines (debug test) | S4-02, S0-07 | drone |
| [x] | S4-07 | Kotlin-level failure tests: `require` in a value class `init`, `lazy` retry (S3-14 / S3-16 follow-up) | S4-02, S2-09 | drone |
| [x] | S4-08 | The standard library throws real exception types (`NoSuchElementException`, ...) instead of string panics | S4-02 | drone |
| [x] | S4-09 | Go runtime panic follow-ups: `GoError` cause, Kotlin-level GoError / RuntimeException tests (S4-03 follow-up, Q140, Q141) | S4-03 | drone |
| [x] | S4-10 | `//line` of the call that closes a try closure (the frame of a try shows the next line; follow-up of S4-06) | S4-06, S0-07 | drone |
| [x] | S4-11 | Discarded inline results and `return` after never-completing blocks (go vet; Q143, Q144) | S4-04 | drone |

## S5 · Go interop (M3)
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | S5-01 | gokt-bind: load packages → JSON schema v1 | S0-00 | scout |
| [x] | S5-02 | gokt-bind: interface satisfaction | S5-01 | drone |
| [x] | S5-03 | Binding cache | S5-01 | drone |
| [x] | S5-04 | Kotlin stub generator | S5-02, S3-13, S4-01 | scout |
| [x] | S5-05 | Intrinsics: `defer`, `go`, `ptr`, `deref` | S1-07 | drone |
| [x] | S5-06 | `Chan<T>` + `select` | S5-05, S3-13 | scout |
| [x] | S5-07 | Codegen for calls into Go (errors, tuples, deref, imports) | S5-04 | scout |
| [x] | S5-08 | Kotlin classes implementing Go interfaces | S5-07 | scout |
| [x] | S5-09 | `@GoTag` + e2e/json | S5-07, S3-02 | drone |
| [x] | S5-10 | e2e: http_server, third_party uuid, `io.Writer` | S5-08, S8-01 | drone |

## S8 · Minimal tooling
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | S8-01 | `gokt build` / `gokt run` (lite) | S0-06, S5-03, S5-04 | drone |
| [x] | S8-02 | Multi-package output: Kotlin package `a.b` -> Go package `<module>/gen/a/b` | S8-01 | scout |
| [x] | S8-03 | IDE support: IntelliJ analyses gokt sources (highlighting, Go imports, run configs; plan S8.4 pulled forward) | S8-01, S5-04 | research → scout |
| [x] | S8-04 | IDE: analyse golden and debug cases one by one (per-case modules; follow-up of S8-03) | S8-03 | research → scout |
| [x] | S8-12 | Unit tests read the pre-S8-04 golden paths (5 failures hidden by the build cache); declare test inputs | S8-04 (its layout, already in the tree; the GUI check does not block) | drone |
| [x] | S8-13 | IDE: the module JDK maps `kotlin.String` / collections to `java.lang` / `java.util` (false red `isEmpty`, `subSequence` errors; Q187) | S8-03 | research → scout |

## Release
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | R-01 | 0.1.0 POC: docs, findings triage, tag | all above | drone |

## v0.2 tooling (after the 0.1.0 POC; scope set by S8-05)
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | S8-05 | v0.2 tooling scope, identifiers (Go module path, plugin/group ID) and release model (ADR) | R-01 | research |
| [x] | S8-14 | Rename the Go module path to `github.com/CaspianVahagn/gokotlin` (and plugin/group IDs) everywhere (ADR-0022) | S8-05 | drone |
| [x] | S8-15 | Correct the identifiers to the real account: `github.com/CaspianVahagn/gokotlin`, `io.github.caspianvahagn` (ADR-0022 amendment) | S8-14 | drone |
| [x] | S8-06 | Gradle plugin `gokotlin`: IDE analysis model, `goktStubs`/`goktBuild`/`goktRun`, toolchain resolution (local via includeBuild) | S8-05, S8-02, S8-03 | scout |
| [x] | S8-07 | `gokt init`: scaffold a minimal project (go.mod, Gradle + plugin, Main.kt, .gitignore, run configs) | S8-06 | drone |
| [x] | S8-08 | `gokt debug` (headless Delve, absolute `//line`) + spike: GoLand / IntelliJ+Go attach with `.kt` breakpoints | S8-01 | research → drone |
| [x] | S8-09 | IntelliJ plugin: `.kt` breakpoints to Delve, Run/Debug on `fun main` | S8-08 (S8-06 dropped by the owner 2026-12-02) | scout |
| [x] | S8-10 | Publishing: rt/bind tags, JitPack artifacts (not Maven Central; plugin via JitPack), gokt binaries, docs/release.md | S8-05, S8-06, R-01 | scout |
| [-] | S8-16 | After alpha: migrate JVM artifacts from JitPack to Maven Central (`io.github.caspianvahagn`) and the plugin to the Gradle Plugin Portal; owner accounts and signing key first | S8-10, owner ends alpha | scout |
| [x] | S8-11 | IntelliJ debugger complete: all breakpoint kinds in `.kt` (line/lambda, conditional, logpoint, method, exception), step filters, Kotlin frames and variable renderers | S8-09 | research → scout |

## Post-POC (grouped from docs/open-questions.md; titles only, refine before starting)
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | P-01 | Export to Go (S6): umbrella of P-37 to P-44, ADR-0030 accepted 2026-12-03 | R-01 | umbrella |
| [x] | P-02 | Coroutines and concurrency (S7): umbrella of P-27 to P-36, research done (ADR-0029 accepted 2026-12-03) | R-01 | umbrella |
| [x] | P-03 | Full gokt CLI (`clean`, `--version`, `bind`, flags) and the config home (`gokt.yaml`, read by the CLI and the Gradle plugin; decided 2026-12-03); `test` split to P-45, `api-dump` is P-43 | R-01 | scout |
| [x] | P-04 | Build-input digest and no-op skip, binding key environment, benchmark script (measured: gin_sqlite 8.3 s no-op, hello 4.5 s); Gradle wiring split to P-48, warm JVM / pre-analysed stdlib to P-49 | R-01 | scout |
| [x] | P-05 | CI: Woodpecker gate and nightly pipelines on linux/arm64 (ADR-0022); release stays manual (owner decision 4 b); Go matrix split to P-50. Owner's first Pi run pending (done/P-05 completion note) | R-01 | scout |
| [x] | P-06 | Sequences | R-01 | scout |
| [x] | P-07 | Unsigned integer types | R-01 | scout |
| [x] | P-08 | Exception and control-flow gaps | R-01 | scout |
| [x] | P-09 | Class model gaps, phase 1: enum entry bodies, `fun interface` SAM, checked `lateinit`, lazy companions, default `toString` (refined) | R-01, P-16 | scout |
| [x] | P-10 | Collections and stdlib gaps, phase 1: statement intrinsics as values, `append` chains, `sumOf`, `Array` API, data classes with collections (refined) | R-01 | scout |
| [x] | P-11 | Go interop gaps, phase 1: named Go types kept (`gin.H`), cross-package interface `implements`, `use` on `io.Closer`, `ptr` of fields (refined) | R-01 | scout |
| [x] | P-12 | String and numeric semantics | R-01 | drone |
| [x] | P-13 | Smart casts, type tests and codegen polish | R-01 | scout |
| [x] | P-14 | e2e: multi-package REST app on gin + modernc.org/sqlite (owner goal; gaps fixed or split into tickets) | R-01, S8-02, S5-10 | research → scout |
| [x] | P-15 | Nested classes (static nested; Q184, P-14 follow-up) | R-01 | scout |
| [x] | P-16 | `object` / `data object` that extends a class (Q185, P-14 follow-up) | R-01, P-15 | scout |
| [x] | P-20 | `@GoTag` without escaping: `@GoTag("json", "id")`, typed `@GoTag.Json("id", omitEmpty = true)`, `@GoTags("json", "yaml", "toml", naming = SnakeCase)` on properties / classes / presets (owner request) | R-01 | scout |
| [x] | P-17 | Generics representation: variance, `T?` arguments, star projections, `Iterable` values (Q47 Q88 Q112 Q113 Q115 Q124 Q128; from P-09); done 2026-12-03 (parts 1 and 2) | R-01, P-09 | research → scout |
| [x] | P-18 | Map/set keys by `equals`/`hashCode`, `rt`-free lookups (Q11 Q67 Q73; from P-10) | R-01, P-10 | research → scout |
| [x] | P-19 | Go generics, wider conversions, transitive bindings in interop (Q156-Q160 Q162 Q164; from P-11) | R-01, P-11 | research → scout |
| [x] | P-21 | Class model gaps, phase 2: what P-09 still reports (top-level `lateinit`, SAM with defaults, entry-body properties, companion `init`, `ClassName@hash` names; Q191-Q194) | P-09 | scout |
| [x] | P-23 | `println(xs)` / `"$xs"` of a local `MutableList` (Q203; internal message today) | P-10 | scout |
| [x] | P-22 | Collections and stdlib gaps, phase 2: nullable collections, rest of the array API, map/set text order (Q197-Q200; from P-10) | R-01, P-10 | scout |
| [x] | P-24 | Everyday stdlib/operator gaps: string `<` / `compareTo`, `isNotEmpty`, `toSet`, set `filter`, map `entries` / `forEach`, descending sorts (Q205-Q207) | P-22 | scout |
| [x] | P-25 | Hash-bucket map for keys by `equals`/`hashCode` (lists, custom `equals`), concrete code only (split from P-18) | P-18 | research → scout |
| [x] | P-26 | Struct type arguments and type-set constraints of Go generics, `fResult` on interfaces (split from P-19; open classes -> P-46, conversions -> P-47) | P-19 | scout |
| [x] | P-27 | Coroutines 1: `suspend` as `func(ctx context.Context, …)`, suspend lambdas, `runBlocking`, `suspend fun main` (ADR-0029) | ADR-0029 accepted | scout |
| [x] | P-28 | Coroutines 2: `coroutineScope`, `launch`, `async`, `supervisorScope`, exceptions across goroutines | P-27 | scout |
| [x] | P-29 | Coroutines 3: `delay`, `withTimeout`, `isActive`, `ensureActive`, `NonCancellable` | P-28 | scout |
| [x] | P-30 | Coroutines 4: `Channel<T>` over Go channels, `produce`, Q154 variance | P-28, P-31 | scout |
| [x] | P-31 | Coroutines 0: inline `select` with non-local `return` / `break` / `continue` (Q153; independent, first) | S5-06 | scout |
| [x] | P-32 | Coroutines 5: `Mutex`, `withLock` | P-28 | drone |
| [x] | P-33 | Coroutines 6: minimal cold `Flow` | P-28 | scout |
| [x] | P-34 | Coroutines 7: `context.Context` into Go library calls | P-29, P-19 | scout |
| [x] | P-35 | Coroutines 8: `-race` gate, traces, debugger frames, e2e fan-out, docs | P-29, P-30, P-32, P-33, P-36 | scout |
| [x] | P-36 | Codegen papercuts from the coroutine work: trailing `return` (Q255), `Nothing` results (Q257), Unit branch as a value (Q258) | P-28 | scout |
| [x] | P-37 | Export 1: surface, names, `@GoName`, exported overloads / name clashes as errors when exporting (Q55 Q86), `tests/interop` harness | ADR-0030 #1 #2 #3 #4 #14 | scout |
| [x] | P-38 | Export 2: default parameters, `@GoOverloads` (S6.3) | P-37, ADR-0030 #9 | scout |
| [x] | P-39 | Export 3: `@Throws` -> `(T, error)` wrappers (S6.4) | P-37, ADR-0030 #5 #6 | scout |
| [x] | P-40 | Export 4: constructors, properties, interfaces, sealed, collections, nullables, `MutableList` (S6.5, Q64) | P-37, ADR-0030 #7 #12 #15 | scout |
| [x] | P-41 | Export 5: open classes and default-body interfaces across packages, the Go-subclass nil trap (Q174 Q283) | P-37, ADR-0030 #8 | scout |
| [x] | P-42 | Export 6: `suspend` functions seen from Go, cancellation (S6.6) | P-37, P-39, ADR-0030 #6 | scout |
| [x] | P-43 | Export 7: `gokt api-dump` / `api-check`, `api.txt` (S6.8) | P-37, ADR-0030 #13 | scout |
| [x] | P-44 | Export 8: `gokt export`, pure-Go `tests/interop/consumer` without JDK (S6.7, S6.9) | P-37, P-43, ADR-0030 #10 #11 #12 | scout |
| [x] | P-45 | `kotlin.test` and `gokt test`: `@Test` to `TestX(t *testing.T)` in `_test.go` (ADR-0031 accepted; from P-03) | R-01, P-03 | research → scout |
| [x] | P-46 | Open classes and Kotlin interfaces implementing Go interfaces (Q164; from P-26) | P-19 | research → scout |
| [x] | P-47 | Remaining Go conversions (arrays, `func() error`, `*int32`, opaque by value, fResult of converted results) and `===` of Go errors (Q160 Q162; from P-26) | P-19 | scout |
| [x] | P-48 | Gradle tasks with inputs/outputs and build cache (from P-04) | P-04 | scout |
| [x] | P-49 | Cold-start cost: warm compiler JVM or pre-analysed stdlib (ADR-0032 accepted: Gradle persistent worker first; from P-04) | P-04 | research → scout |
| [x] | P-50 | Go minor-version matrix and binding goldens per Go version (from P-05) | P-05 | research → scout |
| [x] | P-51 | Native `gokt` launcher written in gokt: Go binary for init/doctor/clean, provisions JDK 25 and compiler jars, delegates build/run to the JVM CLI (ADR-0033 accepted; after P-03) | P-03, S8-10 | research → scout |
| [x] | P-60 | Go package imports with `as` aliases and qualified Go names are not bound (found by P-51) | — | scout |
| [x] | P-61 | `fun main(args: Array<String>)` generates invalid Go (found by P-51) | — | scout |
| [x] | P-62 | `String` / `Char` / collection functions that programs use are missing: `removePrefix`, `substringBefore`, `any`, `isLetterOrDigit`, `ArrayList`, ... (found by P-51) | — | scout |
| [x] | P-63 | `List + List` is a `List<Any>`: `plus(Iterable)` is missing (found by P-51) | — | drone |
| [x] | P-64 | Values of named Go integer types (`os.FileMode`, `time.Duration`) cannot be made from a number (found by P-51) | P-47 | scout |
| [x] | P-65 | Writing Go struct fields of slice and function type: `cmd.Env = list`, `Client.CheckRedirect` (found by P-51) | P-47 | scout |
| [x] | P-66 | A named Go type with value-receiver methods is not a subtype of the Go interface it satisfies: `syscall.Signal` is not an `os.Signal` (found by P-51) | — | scout |
| [x] | P-67 | `!!` on a smart-cast non-null value is `error: unsupported` instead of a warning (found by P-51) | — | drone |
| [x] | P-68 | A Go slice parameter cannot take `null`: `hash.Hash.Sum(nil)` (found by P-51) | — | drone |
| [x] | P-69 | Remove the launcher workarounds for P-61, P-62, P-63, P-67 (`main(args)`, `removePrefix` and friends, `ArrayList`, `list + list`, `!!` after a smart cast); regenerate `gokt/` | P-61, P-62, P-63, P-67 | drone |
| [x] | P-73 | Remove the launcher workarounds for P-60, P-64, P-65, P-66, P-68 (aliased imports, `FileMode`, `Duration`, `cmd.env`, `checkRedirect`, `notify`, `sum(null)`); regenerate `gokt/` | P-60, P-64, P-65, P-66, P-68 | drone |
| [x] | P-74 | Comparison and bit operations on named Go integer types (`d > time.Second`, `mode or ModeDir`) | P-64 | scout |
| [x] | P-75 | Structs and pointer-receiver types of another package that satisfy a Go interface (`implementedBy` beyond named non-struct types) | P-66 | scout |
| [x] | P-76 | Reading Go function fields with an `error` result; `MutableList` fields that Go sees grow | P-65 | scout |
| [x] | P-77 | `substring` with constant out-of-range bounds on a literal is a Go compile error (from the P-62 review) | P-62 | drone |
| [x] | P-78 | `==` / `!=` on named Go integer types (`mode == FileMode(493)`; Q401, from P-73) | P-74 | drone |
| [x] | P-79 | `ifEmpty` / `ifBlank` typed like Kotlin so `s.ifEmpty { null }` compiles (Q400, from P-69) | P-62 | drone |
| [x] | P-80 | Go iterators: `iter.Seq` / `iter.Seq2` as Kotlin `Sequence` (Q157, from P-26) | P-26 | research → scout |
| [x] | P-81 | `@GoOverloads` on constructors (`NewConfig1`; from P-38) | P-38 | scout |
| [x] | P-82 | Gradle tasks `goktExport`, `goktApiDump`, `goktApiCheck`; the plugin builds `gokt-api` (Q412, from P-43 / P-44) | P-43, P-44 | scout |
| [x] | P-83 | `isEmpty` / `isNotEmpty` on primitive arrays (Q409, from P-38) | P-22 | drone |
| [x] | P-84 | `//line` for the temporaries of effectful default arguments (Q419, from P-81) | P-38, P-81 | drone |
| [x] | P-85 | Native `gokt` works from the published release: classpath manifest as a jar (JitPack serves no `.txt`), no checkout path in `gokt-jvm` (found by the alpha.3 smoke test) | P-51 | scout |
| [x] | P-86 | `install.sh`: `curl … \| sh` installer for the native `gokt` (release binary, `SHA256SUMS`) | P-51 | drone |
| [x] | P-87 | `bind cache hit\|miss` lines on every build; misses on the second unchanged build (from the alpha.3 smoke test) | — | drone |
| [x] | P-88 | First build prints 15 `gokt: downloading` lines with full URLs; one line per phase instead (from the alpha.4 smoke test) | P-51 | drone |
| [x] | P-89 | `go install` of gokt / gokt-bind downloads the repository root as a module (2.3 MB) because of the root release tag; `go: downloading` lines in the first build | P-51 | research -> scout |
| [x] | P-90 | `gokt init`: next-step hint suggests `./gradlew` (needs a JDK) instead of `gokt run`; template without a sample test | S8-07, P-45, P-51 | drone |
| [x] | P-91 | Scaffolded projects print Gradle's "Consider enabling configuration cache"; check plugin tasks for configuration-cache compatibility | S8-06 | research -> drone |
| [x] | P-92 | 458 Kotlin compiler warnings in the JVM build (417 `UnsafeDuringIrConstructionAPI` opt-ins) hide new ones | — | drone |
| [x] | P-93 | `docs/dialect.md` "Unsupported in 0.1.0" lists coroutines, export and generic Go calls, which work now | — | drone |
| [x] | P-94 | IntelliJ plugin: find `gokt`, `go` and `dlv` outside the shell PATH (IDE started from the desktop: "Cannot run program gokt"), each configurable in Settings \| Tools \| gokt; stale texts about the JVM gokt | S8-09, P-51, P-86 | scout |
| [x] | P-95 | Release tag scheme of ADR-0037: JitPack tag `X.Y.Z` (no `v`), Go tags `vX.Y.Z`; split Maven and Go version everywhere (after the owner accepts ADR-0037) | P-89 | scout |
| [x] | P-96 | `MutableList<T?>.add(expr)` of a value type emits an unboxed `append` (invalid Go, `go build` fails; found in the playground app) | — | drone |
| [x] | P-97 | IntelliJ plugin clears the module SDK only of the repository's `ide-*` modules: user projects (`<root>.main`) get JDK-mapped builtins, false red on `isEmpty`, `withIndex`, `!in` (Q224, lost from S8-11) | S8-13 | drone |
| [x] | P-98 | Builtin `net/http` DSL `gokotlin.http` in `stdlib/ext/http`: `listenAndServe(addr) { readTimeout = 5.seconds; tlsConfig { }; routes { get("/x") { w, r -> } } }`, every `http.Server` option in the block, all-inline over the bound stubs, added on `import gokotlin.http.*` (new ADR) | — | scout |
| [x] | P-99 | Go-native concurrency DSL `gokotlin.concurrent` in `stdlib/ext/concurrent`: `group(ctx) { go { } }` with first-failure cancel, context helpers, `select` cases `onDone(ctx)` / `onAfter(d)`, `Mutex.withLock`, atomics; docs make goroutines the primary track, coroutines the Kotlin escape hatch (new ADR-0039) | — | research -> scout |
| [x] | P-100 | Bridge from goroutine code into suspend code: `runSuspending(gctx) { api.fetchUser(id) }` calls a suspend function with an explicit Go `Context` (group deadline and cancellation reach it, exceptions reach the group); no `suspend` in the DSL itself (ADR-0039 amendment) | P-99 | scout |
| [x] | P-101 | `goktSync`: one Gradle task (stdlib, stubs, build, api check) registered by the plugin, and run by the IntelliJ plugin after every Gradle sync (setting, no sync loop); docs and init template (Q223) | — | scout |
| [x] | P-102 | Native `gokt` launcher setup UI on charmbracelet huh (proof of concept): spike, ADR-0040 (huh deps in the `gokt` module, plain mode, DSL `gokotlin.tui`, Rosé Pine theme, size budget); the Bubble Tea path moved to P-109 | P-51 | research |
| [x] | P-107 | A Go `*T` parameter that receives a Kotlin `var` gets its address, not a copy (`huh.Input.Value(&name)`; Q457, silent today) | S5-07 | scout |
| [x] | P-108 | Generic Go struct types as values: `huh.NewSelect[T]()`, `Select[T]` as a `Field`, `Accessor[T]` parameters (Q458-Q460) | S5-04, S5-07, P-80 | scout |
| [x] | P-102a | Launcher setup UI on huh: Kotlin DSL `gokotlin.tui` (forms, select / confirm / input / note, spinner, progress line, Rosé Pine huh Theme, plain mode, size budget in `launcherCheck`, launcher-sync for dependencies, docs guide "Using a large Go library: huh") | P-102, P-107, P-108 | scout |
| [x] | P-102b | Launcher JDK discovery with the JDK choice as a huh select form, remembered in ~/.gokt/config before any download | P-102a | scout |
| [x] | P-102c | Launcher project readiness checks, Gradle task discovery incl. custom tasks, command palette as a (filterable) select with descriptions, delegation to goktStubs / goktSync | P-102a, P-102b, P-101 | scout |
| [x] | P-103 | Go imports whose package name differs from the last path element (`tea`, `uv`) get an alias in generated Go (Q444); dependency of P-109 | S5-04 | scout |
| [x] | P-104 | Methods implementing a Go interface keep defined Go func types (`tea.Cmd`) in their signatures; nilable named func results (Q445, Q448); dependency of P-109 | S5-08 | scout |
| [x] | P-105 | `is` / `when` on Go structs held by value in interfaces (`tea.KeyPressMsg`) and named empty interfaces as `Any` (Q446, Q447); silent wrong match, correctness; dependency of P-109 | S3-08, S5-07 | scout |
| [x] | P-106 | Bind numeric and named-type Go constants (`lipgloss.Left`, `time.Millisecond`) (Q450); layout helpers of P-109 | S5-04 | scout |
| [x] | P-109 | Bubble Tea showcase: a full interactive TUI in gokt with a small DSL (interop sandbox and `e2eTest` regression gate, not part of the launcher) | P-103, P-104, P-105, P-106 | scout |
| [x] | P-110 | Go func parameters whose own parameter is a struct by value (`tea.Tick(d, func(time.Time) Msg)`, Q449) | S5-07 | scout |
| [x] | P-111 | Stubs: a method that returns its own receiver type is non-null (fluent builders without `!!` / `rt.NotNil`, Q456) | S5-04 | drone |
| [x] | P-112 | Optimisation: value-receiver builder chains without `rt.Ptr` copies (Q451) | S5-07 | scout |
| [x] | P-113 | Optimisation: `Pair`-returning overrides of Go interface methods without `rt.Pair` (Q452) | S5-08 | scout |
| [x] | P-114 | Small stdlib gaps: `Array.contains`, `StringBuilder(String)` (Q453), `split` with several delimiters, `trimEnd(char)`, `toIntOrNull(radix)`, `maxOfOrNull`, `sortedWith`, `indexOf(x, from)` (Q468) | S2 | drone |
| [x] | P-115 | Spread of Go struct values into a Go variadic, generic Kotlin class implementing a generic Go interface (Q464, Q465) | P-108 | scout |
| [x] | P-116 | Small gaps from the JDK discovery: member callable references, `ArrayList.add(index, e)`, `HashSet`, `computed == nullable` (Q467) | — | scout |
| [x] | P-117 | Embedded resource files: `@GoEmbed` / `src/main/resources` as Go `//go:embed` (ADR-0041) | P-102c | scout |
| [x] | P-119 | Go struct values held in Kotlin passed into Go empty interfaces in Go's form; named empty interfaces kept through type arguments (Q470, Q471) | P-105 | scout |
| [x] | P-120 | Gaps from the Bubble Tea showcase: cross-package calls of Go-method members, vararg of a defined func type, generic class implementing a Go interface, small nullability items (Q474..Q477) | P-109 | scout |
| [x] | P-121 | Readable, fast Go for `sortedBy` / `sortedWith` (`slices.SortStableFunc`) and `maxOfOrNull` (Q473) | P-114 | scout |
| [x] | P-118 | Launcher follow-up: `Resources.kt` → `@GoEmbed`, every fixed `// Qnnn` workaround removed, guide page updated | P-102c, P-103..P-106, P-109..P-117, P-119, P-120 | scout |
| [x] | P-122 | `List<Double>` widened to `List<Double?>` panics at run time (`rt.WidenList`, Q478) | — | scout |
| [x] | P-123 | `List(n) { }` and `map` / `toList` / `filter` on range literals as loops (Q479, Q435) | — | scout |
| [x] | P-124 | Warning-free `gokotlin.http` ext sources, documented stub nullability rule (Q480, Q481) | — | drone · scout |
| [x] | P-125 | Readable Go for `const val` arguments and `Mutex.withLock` (Q482) | — | scout |
| [x] | P-126 | Go build constraints on generated files: `@file:GoBuild("...")` (Q483, ADR-0042; `--tags` moved to P-128) | — | scout |
| [x] | P-127 | `New…`-only non-null results: `regexp.MustCompile` / `text/template.Must` bind as `T?` while `strings.NewReplacer` is `T` (the binder reads the name, Q481) | P-124 | scout |
| [x] | P-128 | Build tags for the binder and the IDE: `gokt build --tags`, `build.tags`, IDE view of constrained files (follow-up of P-126) | P-126 | scout |
| [x] | P-129 | Everyday Kotlin gaps: `typealias`, `+=` on val MutableList, `Comparator`, generic map keys / set elements, `isType`, `withIndex().map` (Q287, Q434, Q216, Q219, Q437, Q435) | — | scout |
| [x] | P-130 | Idiomatic Go output pass: collection chains without `_t` blocks, middleware/receiver/wrapper temporaries (Q215, Q217, Q431, Q432, Q442, Q443) | — | scout |
| [x] | P-131 | Binder gaps: untyped constants, `ctx.err()`, `time.After`, iterator conversions, open classes as Go interface impls (Q429, Q440, Q441, Q418, Q164, Q201) | P-127 | scout |
| [x] | P-132 | Tooling robustness: bind cache key incl. gokt-bind version, JDK refresh, `--verbose`, go.mod rewrites (Q204, Q353, Q355, Q356, Q422, Q423) | P-128 | scout |
| [x] | P-133 | Export-to-Go polish: `internal`, extension/companion names, `api.txt` gaps, `@Throws`/`@GoOverloads` (Q282..Q417) | — | scout |
| [x] | P-134 | Docs hygiene + open-questions triage; owner decisions: `UInt` stays 64-bit, `split("")` keeps Go semantics (Q213, Q433, Q436, Q438, Q472) | — | drone |
| [x] | P-135 | **Low priority.** Coroutine papercuts left by P-27..P-36 (Q248, Q251, Q253, Q254, Q256, Q259, Q261, Q263, Q264, Q267, Q269, Q279) | — | scout |
| [-] | P-136 | **Owner (manual, step-by-step blocks A-E).** Owner-run IDE, CI and release checks, and the deferred `gokt serve` decision (Q171, Q176, Q177, Q179, Q189, Q222, Q229, Q246, Q318, Q319, Q354, Q390..Q398, Q421) | — | owner |
| [x] | P-137 | Channels of Go structs by value (`time.After`, `Ticker.C`) and aliased named types in nested positions (Q441, Q201; split from P-131) | P-131 | scout |
| [x] | P-138 | Readable output, second half: noinline lambda temporaries, `_this_<type>` receiver names, forwarding `runSuspending` wrapper, dead locals (Q215, Q431, Q432, Q442, Q443; follow-up of P-130) | P-130 | scout |
| [x] | P-139 | `@Throws` on generic functions, cancellation as context errors (Q407, Q416; split from P-133) | — | scout |
| [x] | P-140 | Generic lowering gaps that emit invalid Go (`m[k] ?: throw` with a type-parameter value, missing `comparable` in generic class members), non-null Go channel results, `for` over `RecvValChan` (found by P-139) | P-129, P-137 | scout |
| [x] | P-141 | Readable output, third pass: dispatcher `launch`/`async` block temporaries, `val x = if/when` result temporary, beta reduction with name clashes (Q485) | P-138 | scout |
| [x] | P-142 | Fused loops for eager collection chains (`filter.map`, terminals without a slice, early exit), gated on effect-free lambdas; ADR replaces S2-04 "no fusion" | — | scout |
| [x] | P-143 | Collection fusion gaps: user `inline` functions / getters / chains over the caller's lambdas, `withIndex`, lambdas with statements, readable fused output, `= xs.forEach { }` expression body, guide page on what fuses (Q488, Q490, Q491) | P-142 | major |
| [x] | P-144 | Top-level property initializers with inline collection calls compile (and fuse), found by P-143 (Q492) | P-143 | scout |
| [x] | P-145 | gokt-to-gokotlin library dependency that keeps the Kotlin surface (receiver lambdas, defaults, sealed, inline); ADR-0045 (GK-001) | — | scout |
| [x] | P-146 | `Array` slice operations: `drop`, `take`, `dropLast`, `takeLast`, `slice` (GK-003, Q53) | — | drone |
| [x] | P-147 | Fused results stay bare slices when passed to constructors, stored in fields or held as `List?` (GK-006) | — | scout |
| [x] | P-148 | `gokotlin.*` annotations: imports in the agents reference, import hint in the unresolved-reference diagnostic (GK-004) | — | drone |
| [x] | P-149 | Program directory name: `program` key in `gokt.yaml` (GK-007) | — | drone |
| [x] | P-150 | **High priority.** Dead branches from inlined constant arguments (`if 1 < 0 {` in `drop` / `take`): fold constant comparisons inside inlined code, 64-bit only (found reviewing P-146) | — | scout |
| [x] | P-151 | **High priority.** Stdlib gaps from genki: `String.toByteArray()`, `String(bytes)`, `List<Byte>.decodeToString()` without double copy, `MutableList.sort*`, `assertNotNull` contract (GK-009, GK-012, GK-013) | — | drone |
| [x] | P-152 | **High priority.** Docs: `go { }` needs no import, `ptr` for Go out-params, `unmarshal` writes `val`s, `GoError.message` (GK-010, GK-011, GK-014, GK-015) | — | drone |
| [x] | P-153 | **High priority.** Go struct embedding from Kotlin: `@GoEmbedded` property, ADR in the ticket (GK-016) | — | scout |
| [x] | P-154 | Stubs: a named Go func type (`tea.Cmd`) is `Cmd?` like an anonymous func value, so `Cmd?` overrides of `tea.Model` are valid Kotlin (IDE error in genki) | — | drone |
| [x] | P-155 | **High priority.** The compiler accepts overrides with a wider return type (`String?` for `String`): enable Kotlin's override type checks (ADR-0001) | P-154 | scout |
| [x] | P-156 | **High priority.** Inline reified member of a generic class: substitute the class type parameters (no Go `any`) (GK-035) | — | scout |
| [x] | P-157 | **High priority.** Reified `as T` / `as? T` lower like non-generic casts; identity cast is a no-op (GK-023) | — | scout |
| [x] | P-158 | **High priority.** Named Go map / slice types constructible: `Header()` -> `make(http.Header)` (GK-019) | — | scout |
| [x] | P-159 | **High priority.** Diagnostic for a test-source declaration referenced from another package (GK-029) | — | scout |
| [x] | P-160 | Non-null Go interface results: `(T, error)` and a `bind.nonNull` list in `gokt.yaml`; ADR (GK-025) | P-154 | scout |
| [x] | P-161 | Stdlib gaps: `toMutableMap`, `toMap`, `String.dropLast`, `Array.joinToString` (GK-020) | — | drone |
| [x] | P-162 | `go.*` vs `gokotlin.*` name collisions: one `Int.seconds`, `background()`, qualified ambiguity diagnostics (GK-021, GK-030) | P-160 | major |
| [x] | P-163 | Type/function name clash in Go: the function yields, the type keeps its name; ADR (GK-031, GK-005) | — | scout |
| [x] | P-164 | Nullable vararg spread into a Go variadic (GK-026) | P-154 | drone |
| [x] | P-165 | Diagnostic for `import go.crypto.sha256` (package as a qualifier) (GK-028) | — | drone |
| [x] | P-166 | Bind Go `[]byte` as `ByteArray`; ADR-0009 amendment (GK-036) | P-154, P-160 | scout |
| [x] | P-167 | `gokt run` exits with the program's code; compiler version in the build cache key (GK-032) | — | drone |
| [x] | P-168 | `gokt init` template lists `dependencies:` / `program:`; stub KDoc for thrown errors of multi-result Go calls (GK-037, GK-033) | — | drone |
| [x] | P-169 | Gradle workspace with several gokt projects (one `fun main` each): `gokt init --workspace`, `gokt add app|lib` edit `settings.gradle.kts` / `go.work` (GK-002) | P-168 | major |
| [x] | P-170 | `gokt add app|lib` in an existing project: the project stays the Gradle root, the new one is included next to it; `gokt add dep` (GK-002) | P-169 | major |
| [x] | P-171 | Library boundary check (P-145) misses `internal` enum entries and type arguments (found in P-159) | — | major |
| [x] | P-172 | Native `gokt` at the root of a workspace (no `go.mod`): `gokt tasks`, palette, `gokt sync`, `gokt doctor` across the projects (found in P-169) | P-169 | major |
| [x] | P-173 | `gokt bind` / `goktStubs` bind the `go.*` imports of the tests too (Q512, found in P-169) | — | major |
| [x] | P-174 | `gokt add --move-root`: move a root project into a subdirectory, the root becomes a workspace (Q515, deferred from P-170) | P-170 | major |
| [x] | P-175 | `@GoEmbed` resources of a dependency go with its code (GK-039, blocker) | — | major |
| [x] | P-176 | List lookups use data-class equality like `==` (GK-043) | — | major |
| [x] | P-177 | `as? T` in an inline reified member of a generic class emits broken Go (GK-048) | P-156, P-157 | major |
| [x] | P-178 | `gokt build` in a directory with `gokt.yaml` but no `go.mod` must not build the parent project (GK-040) | — | major |
| [x] | P-179 | A program with `dependencies:` gets a complete `go.mod`/`go.sum` (GK-041) | — | major |
| [x] | P-180 | `import gokotlin.concurrent.Chan` names where `Chan` lives (GK-044) | — | major |
| [x] | P-181 | Readable Go file modes: an octal form for `FileMode` (GK-045) | — | major |
| [x] | P-182 | Bind rune constants above the Unicode range (GK-046) | — | major |
| [x] | P-183 | Do not recompile a dependency for every consumer (GK-042) | P-175 | major |
| [x] | P-198 | Analyse and generate a gokt library once, not in every consumer (ADR-0045 B', amendment 2026-12-14) | P-198a..f | umbrella: closes with P-198a..f |
| [x] | P-198a | Re-measure the library header on master (cold + `gokt serve` warm, genki `app/`) | P-183 | research |
| [x] | P-198b | Library header emission from FIR with Go names | P-198a | major |
| [x] | P-198c | Consumer side: library header declarations as a foreign Go package | P-198b | major |
| [x] | P-198d | Library mode: compile a library alone, helpers of a demand set | P-198b | major |
| [x] | P-198e | Library cache: key, demand set, relocating copy, byte-identical `gen/` | P-198c, P-198d | major |
| [x] | P-198f | Library cache parity: `@file:GoBuild`, `@GoEmbed`/resources, `internal`, `module:` libraries | P-198e | major |
| [x] | P-199 | Import diagnostics from the FIR tree, not from regexes over source lines and messages (Driver.kt P-60/P-162/P-165/P-180) | P-193 | major |
| [x] | P-184 | Reified casts of a primitive, `String` or `null` operand after inlining (Q517) | P-157, P-177 | major |
| [x] | P-185 | Golden `export_suspend` is timing-dependent | — | major |
| [x] | P-186 | `go.work` written by `gokt init --workspace` / `gokt add` lists a `go` line older than its modules (GK-049) | P-169, P-170 | major |
| [x] | P-187 | Unresolved extension in a destructuring declaration: one error with an import hint instead of a cascade (GK-030 remainder) | P-162 | major |
| [x] | P-188 | Machine-wide memory budget for warm compiler workers: parallel builds / TestKit / IDE goktSync must not exhaust RAM (OOM 2026-12-10) | P-49, P-101 | major |
| [x] | P-189 | IDE: a `path:` library inside the same Gradle build is a module dependency, not a second source root (false "conflicting overloads", genki) | P-145, P-169 | major |
| [x] | P-190 | `Pair(null, "text")` returned as `Pair<T?, String?>` panics at run time (`rt.WidenPair`, string to *string; found in P-174) | — | major |
| [x] | P-191 | A counting `for` loop whose body ends in `return` is "unsupported: counting loop without its step" (found in P-186) | — | major |
| [x] | P-192 | Tuple widening of a nested tuple, a function component or a box to `Any?` (found in P-190) | P-190 | major |
| [x] | P-193 | P-187's cascade filter on the FIR tree instead of a text scan (brace counting, Q539, Q540) | P-187 | major |
| [x] | P-194 | Widening holes next to tuples: a `Map` component of a tuple, a list of boxes / tuples / functions inside a function type (found in P-192, Q542, Q543) | P-192 | major |
| [x] | P-195 | `==` of a Pair and its widened copy is `false` (found in P-192, Q541) | P-192 | major |
| [x] | P-196 | `Map<K, V?>[key]` on a map read from a tuple emits `**V` (vet error, found in P-192) | — | major |
| [x] | P-197 | `toList()` / `toMutableList()` of a list is `slices.Clone`, not a `make` + `for` copy loop (owner request) | — | major |
| [x] | P-200 | Go binding and extension discovery from the parsed import directives, not from regexes over source lines (found in P-199) | P-199 | major |
| [x] | P-201 | Function-type adapters of a `MutableList` / `Iterable` / `Set` result, and `Set` covariance: Go that does not compile (found in P-194) | P-194 | major |
| [x] | P-202 | `mapOf("a" to 1.5)` declared as `Map<String, Double?>` is made at the declared type, not reported (found in P-196) | P-196 | major |
| [x] | P-203 | A box given as `Comparable<*>?` (the inferred type of a mixed literal) keeps the box: `is Double` is `false` (found in P-196, Q548) | — | major |
| [x] | P-204 | Copies that are `slices.Clone` of a nil Go slice give `null`, not an empty list (`Array.toList`, `toTypedArray`, `copyOf`, `sortedBy`; found in P-197) | P-197 | major |
| [x] | P-205 | Project layout checks (`package`, `fun main`, library `go.*` imports) and `@GoBlankImport` from the parsed sources, not from regexes over source lines (found in P-200) | P-200 | major |
| [x] | P-206 | Parsed layout facts kept with the build digest (a no-op `gokt build` does not parse, Q552); one `fun main` rule for `gokt build`, `gokt add` (JVM, native) and the plugin, `suspend fun main` included (Q553, owner option a) | P-205 | major |
| [x] | P-207 | `is` / `as` / `as?` on a `Comparable<*>` operand (the value type of a mixed literal) is reported, though Go's type is `any` (found in P-203) | P-203 | major |
| [x] | P-208 | A class of the user's code that implements `Iterable<Sq>`, given as `Iterable<Shape>`: Go that does not compile (found in P-201) | P-201 | major |
| [x] | P-209 | An interface of the user's code that extends `Iterable<Sq>` is no Go `rt.Iterable` (found in P-208) | P-208 | major |
| [x] | P-210 | `Iterable<Sq>` (a value of the stdlib type) given as `Iterable<Shape>` could be the view `rt.WidenIterable` (found in P-208) | P-208 | major |
| [x] | P-211 | `"$v"` of a `Comparable<*>`, a `var` of `Iterable` type declared as `rt.SliceIterable`, a type switch on a smart-cast final class: Go that does not compile or a needless diagnostic (found in P-207/P-208) | P-207, P-208 | major |
| [x] | P-212 | The smart cast of a nullable interface value to a nullable final class panics on null (found in P-211, Q559) | — | major |
| [x] | P-213 | A class of the program that implements `Iterator<Sq>` given as `Iterator<Shape>`: Go that does not compile (found in P-209, Q560) | P-208 | major |
| [x] | P-214 | `println` of a null `Iterable?` prints `<nil>`, `"$shapes"` of an `Iterable` is reported, `Iterable<T>.sumOf` and other everyday extensions missing on `Iterable` (found in the docs pass) | P-208, P-211 | major |
| [x] | P-215 | A `MutableList` given as an `Iterable` (`rt.SliceIterable[T](*ml)`) does not see a later `add` (found in P-214, Q561) | — | major |
| [x] | P-216 | A `when` branch `is Sq?` of a type switch does not match null: Kotlin's branch, Go's `default` (found in P-212, Q562) | — | major |
| [x] | P-217 | A top-level `var x: Iterable<T> = listOf(...)` is declared at the Go type of its first value: a later `x = other` is a vet error (found in P-215, Q564) | — | major |
| [x] | P-218 | A type test of a type-parameter operand sees a typed nil pointer (`T = Circle?`) and a box (`T = Int?`) as their Go types (found in P-216, Q565) | — | major |
| [x] | P-219 | A value of a type parameter given to `Any` / `Any?` keeps a typed nil pointer (`T = String?`) or a box (`T = Int?`): a later `is Int` / `== null` of the `Any` is wrong (found in P-218, Q567) | P-218 | major |
| [x] | P-220 | IDE probe: `Modifier 'external' is not applicable to 'class'` in the `gokotlin.concurrent` ext stub (`external class Group`), pre-existing; after the 0.6.0-alpha release | P-189 | major |
| [x] | P-221 | A box (`Int?`) given to a `vararg` `Any?` element or a Go `...any` keeps the box (found in P-219, Q568) | P-219 | major |
| [x] | P-222 | A value of a type parameter given to an interface type keeps a typed nil; a `List<T : Any>` widened to `List<Any>` keeps a box (found in P-219, Q569) | P-219 | major |
| [x] | P-223 | IntelliJ plugin: an empty `gokotlin` SDK type on gokt modules instead of `<No SDK>`, so the "Project JDK is not defined / Setup SDK" banner goes away without JDK mapping (split from P-136 A3/E3, Q189) | — | major |
| [x] | P-224 | A spread of an array whose Go element type differs from the vararg's (`*arrayOf<Int?>(n)` into `vararg xs: Any?`) is Go that does not compile; after the 0.6.0-alpha release (found in P-221, Q570) | P-221 | major |
| [x] | P-225 | A nullable class reference (`Tag?`) given to `add` / `set` / `put` of a collection of an interface keeps the typed nil (found in P-222, Q572) | P-222 | major |
| [x] | P-226 | A nullable value class (`Label?`, a box) given to an interface keeps the box: `n is Label` is false (found in P-225, Q575) | P-225 | major |
| [x] | P-227 | A local `Any` / `Comparable<*>` is declared at the Go type of its initializer: a later `x = "t"` or a smart cast is a vet error (found in P-217, Q576) | P-217 | major |
| [x] | P-228 | A `T` holding the box of a non-scalar value class (`Ids?`) given to an interface keeps the box (found in P-226, Q579) | P-226 | major |
| [x] | P-229 | ~7 s of every cold build in sequential `go list` name-resolution probes (`GoBindings.requiredModule`; found in the P-198 spike) | P-183 | major |
| [x] | P-230 | A default argument that names a private declaration of another package is Go that does not compile (found in the P-198 spike) | — | major |
| [x] | P-231 | Stdlib gaps: `String.toLongOrNull()`, `List.subList` / `takeLast` / `dropLast`, `ByteArray + ByteArray` (GK-056, GK-057, GK-076, GK-086) | — | major |
| [x] | P-232 | An elvis in an `else if` condition loses its temp (Go does not compile); an `if` expression in a `select` case argument is rejected (GK-090, GK-088) | — | major |
| [x] | P-233 | Invoking a function value with a `(Long?) -> R` parameter does not convert the argument (GK-074) | — | major |
| [x] | P-234 | `return` inside `while (true)` inside `try`/`finally`: Go "missing return" (GK-079) | — | major |
| [x] | P-235 | A `ByteArray` given to Go as `any` (or `ptr(bytes)`) is a `[]int8`: `database/sql`, `encoding/json`, `fmt` see the wrong type (GK-073) | — | major |
| [x] | P-236 | Binder: built-in never-nil list for well-known stdlib symbols, `[]byte` parameters accept null (GK-058, GK-063, GK-075) | — | major |
| [x] | P-237 | `gokotlin.http`: request-side helpers `r.json<T>(maxBytes)`, `r.query(name)` (GK-063) | P-236 | major |
| [x] | P-238 | A consumer's first build: `go.mod` / `go.sum` completed for the libraries' Go modules before binding (GK-059, GK-080) | P-179 | major |
| [x] | P-239 | `gokt test -- ./pkg/` narrows the packages; a hint when a parent `go.work` does not list the project (GK-084, GK-093) | — | major |
| [x] | P-240 | Diagnostic papercuts: embedded-field hint, same-named private classes, local-class cascade, `toString()` of a Go `Stringer`, `onTimeout`, the `_2` hint (GK-060, 061, 062, 069, 071, 091) | — | major |
| [x] | P-241 | Docs: goroutine exceptions, all `select` cases, `doctor` vs `setup`, test-binary child process, caches under `HOME`, limitations; won't-fix GK-054 rest, GK-082, GK-094 | P-231..P-240 | major |
| [x] | P-242 | An `if` / `when` used as a value is built where the value is used: `return` per branch, the real variable per branch (readable Go) | — | major |
| [x] | P-243 | Fewer temporaries around nullable values: no `else` after a jump, no copy of a plain local, no `= nil`, `*v` after a nil check, dense numbering | P-242 | major |
| [x] | P-244 | `m[k] ?: d` and friends as `v, ok := m[k]` instead of a heap-allocated `rt.Lookup` box | P-243 | major |
| [x] | P-245 | Rename a Kotlin name only on a real Go clash (`bytes_`, local named like its package) | — | major |
| [x] | P-246 | `try` without closures: Go errors as `if err != nil`, whole-body `try` with the function's `defer`, `finally`/`use` as `defer` (ADR-0006 amendment) | P-242, P-243 | major |
| [x] | P-247 | KDoc as Go doc comments; constants as written (`1 << 10`, `1_000_000`) | — | major |
| [x] | P-248 | `use { }` and other inlined / nested `try` shapes without closures; several Go calls in one error check (follow-up of P-246) | P-246 | major |
| [x] | P-249 | Warm compiler worker: no heap growth across builds (Q612, ~235 MB per genki build, OOM at `-Xmx2g`) | — | major |
| [x] | P-250 | JVM runtime tuning: JDK 25 AOT cache per toolchain, measured heap/GC/JIT per process, `org.gradle.jvmargs` in repo and scaffold | — | major |
| [x] | P-251 | No JVM for a no-op build: the build digest in the native `gokt` | — | major |
| [x] | P-252a | Compile request: the native `gokt` resolves (layout, `gokt.yaml`, dependencies, go.mod), the JVM compiles; native build/run/test (ADR-0033 amendment P-252, option A) | P-251 | major |
| [x] | P-252b | `export`, `api-dump`, `api-check`, `debug` orchestrated by the native `gokt` | P-252a | major |
| [x] | P-252c | Gradle plugin (provisions native `gokt`), `gokt-jvm`, e2e runner, cli tests on compile requests; the JVM stops resolving | P-252a, P-252b | major |
| [x] | P-252d | The JVM's `init`/`add`/`move-root`/`clean` forward to the native `gokt` (or are removed) | — | major |
| [x] | P-253 | Binding and stub generation in the native `gokt`; stubs written once per cache key | P-252a | major |
| [x] | P-254 | `gokt serve`: one warm compiler per user and toolchain, shared by CLI, Gradle and IDE; per-daemon workers removed | P-249, P-250, P-252a, P-252c | major |
| [x] | P-255a | A build does not run the checkers over the stdlib | P-253 | sentinel |
| [-] | P-255 | **Parked (owner review, 2026-12-13): proposal in the ticket, split into P-255a (no FIR checkers on stubs/stdlib, spike) and P-255b (pruned compile stubs, IDE keeps all, fallback to the full set).** P-255a is done (2026-12-26), P-255b stays parked. Less frontend input | P-253 | parked |
| [x] | P-256 | Generated Go that does not compile or fails `go vet`: `Nothing` call in a `when` expression body (Q613), `main = runBlocking { }` with a non-Unit value (Q609), code after an all-returning `select` (Q605); `println(Enum.entries)` in Go slice format (Q608) | — | major |
| [x] | P-257 | Stdlib gaps hit by the launcher: `String.startsWith(prefix, startIndex)`, `StringBuilder.isNotEmpty()` / `clear()` / `setLength(0)` (Q615, Q620) | — | drone |
| [x] | P-258 | Stdlib gaps hit by the native binding: `String.toULongOrNull()`, `arrayListOf`, `sortedWith` on a `Set` / `Iterable`, `List.single()` (Q630) | — | drone |
| [x] | P-259 | Generated Go that does not compile: non-null value assigned to a top-level `var x: String?`, the loop variable over a `List<MutableList<T>>`; `MutableList?` safe calls unsupported (Q631) | — | major |
| [x] | P-260 | The JVM binder and stub generator go: driver tests and goldens on the native `gokt`'s stubs; what a request without stubs gets (Q634, from P-252c) | P-252c, P-253 | major |
| [x] | P-261 | A `when` exhaustive only through an earlier `return` (negative smart cast): `noWhenBranchMatchedException` intrinsic lowered to a Go panic (GK-104) | — | major |
| [x] | P-262 | `mapOf` rejects an `a to b` entry hoisted before a later inline call with a local (GK-101) | — | major |
| [x] | P-263 | `Array` / `vararg` has no `map` / `filter` / `forEach` / `any` … (GK-103) | — | scout |
| [x] | P-264 | `gokt build` without dependencies leaves `go.sum` without the `rt` hash: plain `go build` fails (GK-099) | — | scout |
| [x] | P-265 | `-PideProbe` crashes in the JVM backend (`kotlin/ranges/ClosedRange`): stop after the frontend (GK-100) | — | scout |
| [x] | P-266 | `gokt doctor` warnings for a Gradle-less project, `bind.nonNull` warning for a test-only symbol (GK-097, GK-098) | — | drone |
| [x] | P-268 | `null` for a `[]byte` parameter of a Go interface method (`AEAD.Seal(nil, …, nil)`, GK-075 rest) | — | scout |
| [x] | P-269 | Release notes per release: `CHANGELOG.md` + GitHub release body (GK-106) | — | drone |
| [x] | P-270 | **Silently wrong:** a Go struct value (`slog.Attr`) given to a Go `...any` is passed as `rt.Ptr(...)` (`!BADKEY`, vet fails) (DSL spec X2) | — | major |
| [x] | P-271 | Any call of an inline function with a `vararg` parameter fails: `unsupported: vararg outside of a call` (DSL spec X1) | — | major |
| [x] | P-272 | Error-checked body with several Go calls; `defer c.Unlock()` for a `finally` calling a receiver method (rest of P-248) | P-248 | major |
| [x] | P-273 | **Silently wrong:** inline body with an early `return` ending in `if (c) return a else return b` loops for ever (ReturnableBlocks) | — | major |
| [x] | P-274 | **Silently wrong:** a `vararg` element that reads a `var` is read after a later element's call that changes it (`listOf(n, inc())` gives `[1, 1]`) (Q672) | — | major |
| [x] | P-275 | **Silently wrong:** a `List` / `Map` element read before a call that changes it is read after the call (`listOf(ml[0], setMl())` gives `[9, 0]`) (Q674) | P-274 | major |

## Stdlib workflow DSLs (spec 08, order of §7.2)

| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | P-276 | `gokotlin.json`: toJson, decodeJson(target), forEachJson, jsonDecoder/jsonEncoder (spec 08 §2) | — | scout |
| [x] | P-277 | `gokotlin.httptest` phase 1: serve, serveJson, bodyText, withTestServer (spec 08 §6) | — | scout |
| [x] | P-278 | Built-in `bind.nonNull` entries for slog, sql and testing (spec 08 X4) | — | scout |
| [x] | P-279 | `gokotlin.sql` reads: queryAll, queryFirst(OrNull), forEachRow, isNoRows (spec 08 §1) | P-271 | scout |
| [x] | P-280 | `gokotlin.sql` `transaction { }` on DB, ctx form with TxOptions on DB and Conn (spec 08 §1) | P-278, P-279 | scout |
| [x] | P-281 | `gokotlin.fs` files and lifetimes: readText, writeText, mkdirAll, exists, copyTree, writeAtomic, withTempDir (spec 08 §3) | — | scout |
| [x] | P-282 | `gokotlin.exec` core: command { }, inheritEnv, inheritIO, outputText, runExitCode, GoError.exitCode (spec 08 §5) | P-271 | scout |
| [x] | P-283 | `gokotlin.slog`: jsonLogger, textLogger, attr, ifEnabled + docs page (spec 08 §4) | P-278 | scout |
| [x] | P-284 | `@Test fun x(t: T)`: a Kotlin test gets Go's `*testing.T` (spec 08 X7, ADR-0031 amendment) | — | major |
| [x] | P-285 | `gokotlin.testing`: rt.Subtest and T.subtest; `gokotlin.httptest`: T.testServer (spec 08 §6 phase 2) | P-277, P-278, P-284 | scout |
| [x] | P-286 | `gokotlin.exec`: forEachOutputLine, terminateGracefully (spec 08 §5) | P-282, P-287 | scout |
| [x] | P-287 | A Kotlin lambda as a named Go func type with an `error` result (`fs.WalkDirFunc`) (spec 08 X3) | — | major |
| [x] | P-288 | `gokotlin.fs` walk and walkFiles over a path and an fs.FS (spec 08 §3) | P-281, P-287 | scout |
| [x] | P-289 | Zero value of a reified type parameter: `var v: T` is Go's `var v T` (spec 08 X5) | — | major |
| [x] | P-290 | `decodeJson<T>()` and `queryValue<T>` / `queryValueOrNull<T>` (spec 08 §1, §2) | P-276, P-279, P-289 | scout |
| [x] | P-291 | Readable Go polish found by the DSL probes: `string(b)`, discarded results (spec 08 X8) | — | major |
| [x] | P-292 | `gokotlin.http` client part: client { baseUrl }, get/post with text or JSON target (spec 08 OQ2) | P-276, P-277 | scout |
| [x] | P-293 | Warn when a Kotlin `Pair` goes into a Go `...any` (`log.info("m", "k" to v)` prints `!BADKEY`) | P-283 | major |
| [x] | P-294 | Inline call in statement position: Unit lambda with a non-local `return` fails with `unsupported: type kotlin.Unit` (Q698) | — | major |

## Genki findings (`genki/docs/gokotlin-findings.md`, open on v0.7.1-alpha)

GK-042 is P-198 (B', split into P-198a..f, 2026-12-14); GK-068 is won't fix (CHANGELOG).

| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | P-295 | Go package as a qualifier: `import go.crypto.sha256`, `sha256.new()` (GK-028, Q502) | — | major |
| [x] | P-296 | Share test helpers across packages (GK-029, Q505) | — (decided 2026-12-13: `src/testFixtures/kotlin`) | scout |
| [x] | P-297 | `[]byte` parameters nil-able: `AEAD.Seal/Open` `additionalData` (GK-075 rest) | — | scout |
| [x] | P-298 | `//line` paths of a program resolve below `gen/cmd/<program>/` (GK-107) | — | scout |
| [x] | P-299 | Trace of a caught Go runtime panic: throw site first, each function once (GK-108) | — | scout |
| [x] | P-300 | Warn in a plain library build on mangled exported overload names (GK-110, GK-005) | — | scout |
| [x] | P-301 | `String.trimIndent()` / `trimMargin()`, folded for constant raw strings | — | scout |
| [x] | P-302 | `::class.simpleName` (class literal and instance) does not resolve, D19 unverified | — | scout |
| [x] | P-303 | Go package qualifiers generated on demand only (P-295 cost: +49 % stubs, +12 % build) | P-295 | major |

## Genki findings (`genki/docs/gokotlin-findings.md`, open on v0.8.0-alpha)

GK-112 is a regression of P-287. Reproduced on v0.8.0-alpha 2026-12-13: GK-112, GK-113, GK-116 (patterns 2, 3 in the goldens).

| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | P-304 | **Regression.** Go value of an aliased func type back to Go: `client.New(client.WithHostFromEnv())` (GK-112, P-287) | — | major |
| [x] | P-305 | `Map.map { (k, v) -> }`, `mapNotNull`, `flatMap`, `any`/`all`/`count` on a `Map` (GK-113) | — | scout |
| [x] | P-306 | Release warms proxy/sum.golang.org for every module path; hint names `GONOSUMDB` (GK-114) | — | scout |
| [x] | P-307 | Test fixtures of a `path:` dependency in the consumer's tests, or a message (GK-115) | — (option A, owner 2026-12-13) | scout |
| [x] | P-308 | Small redundancies in the Go of the inlined DSLs (GK-116) | — | major |
| [x] | P-309 | **Silently wrong.** `ptr` of an inline function's parameter / receiver takes the address of a temporary copy | — | major |
| [-] | P-310 | Pointers: explicit `x.ptr` on known types, `GoOut` out-parameters, coded diagnostics, IDE folding (spike first: out-parameter detection cost) | P-309 | research → major |
| [-] | P-311 | Go reflection and gokt: research the hazard, guidance and checks (owner: later) | — | research |

## gokt-1brc findings (port of benhoyt/go-1brc, `../gokotlin/gokt-1brc`; other findings Q773..Q779)

| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | P-312 | `ByteArray.view(from, to)` and `decodeToString(from, to)`: byte ranges without a copy (ADR-0053) | — | scout |

## gokt-realword findings (port of raeperd/realworld.go, `../gokotlin/gokt-realword`)

| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | P-313 | RealWorld port findings RW-01..RW-16: JWT `Keyfunc` / `MapClaims` / nil interface results, JSON `null` into nested classes, `Exception(expr)`, stdlib gaps, Go noise (index; split into P-314..P-320, RW-10 joined P-310) | — | major / scout / drone per item |
| [x] | P-314 | Lambda for a named Go func type with `(T, error)` results (`jwt.Keyfunc`, RW-02) | — | major |
| [x] | P-315 | Kotlin implementations of Go interfaces may return nil; `io.Discard`, `Listener.Addr` non-null (RW-03, RW-16) | — | major |
| [x] | P-316 | Indexing and iteration on Go defined map types (`jwt.MapClaims`, RW-01) | — | major |
| [x] | P-317 | `: Exception(<expression>)` supertype call; local classes (RW-04, RW-07) | — | major |
| [x] | P-318 | Stdlib gaps: `toString()` of StringBuilder / Exception, `MutableSet.addAll`, `n * Millisecond`, non-null `GoError.message` (RW-05, -06, -08, -12) | — | scout |
| [x] | P-319 | JSON `null` into non-null nested class property; `Handler.wrap`; JSON error text / decoder docs (RW-09, -11, -14) | — | scout |
| [x] | P-320 | Readable Go: redundant `rt.NonNil`, KDoc blank line, `*&` reads, spread copies; inline `try` bodies (RW-15, RW-13) | P-315 | major |
| [x] | P-321 | **Silently wrong.** Enum secondary constructor with a computed `this(...)` argument skips the primary's `init` (Q786) | P-317 | major |
| [x] | P-322 | Cast a Go interface value to a bound Go class (`token.claims as MapClaims`, Q787) | P-316 | major |
| [x] | P-323 | Enum entry arguments that need statements (`A(listOf("x").joinToString("+"))`, Q792) | P-321 | major |

## goktmark findings (port of yuin/goldmark v2.2.0, `../../gokotlin/goktmark`)

Priority order = table order (P-324 explains the ranking). **Blocks goktmark** = the showcase cannot reach its goal (nesting DSL, allocation parity) without it.

| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | P-324 | goktmark findings MK-01..MK-31 (index; split into P-325..P-338) | — | — |
| [x] | P-325 | **Silently wrong.** Empty `vararg` array read as `null` by a nullable array (MK-17) | — | major |
| [x] | P-326 | **Blocks goktmark.** Compile time exponential in long `\|\|` chains / range `when` (MK-03) | — | major |
| [x] | P-327 | **Blocks goktmark.** Value class over an interface: invalid Go (MK-26) | — | major |
| [x] | P-328 | Invalid Go: shadowing `var n = n`, unused inline temporary, cross-package `protected` (MK-05, MK-12, MK-11) | — | major |
| [x] | P-329 | Go sentinel errors (`io.EOF`) from Kotlin implementations of Go interfaces (MK-18) | P-314 | major |
| [x] | P-330 | `rt` without `net/http`: HTTP client support in a subpackage (MK-24) | — | scout |
| [x] | P-331 | **Blocks goktmark.** No hidden allocations: `!!` on slices, `Pair` results of inline functions (MK-23, MK-22) | — | major |
| [x] | P-332 | **Blocks goktmark.** Research: struct values, multiple results for `Pair` / `Triple` (MK-04, Q790) | P-331 | research → major |
| [x] | P-333 | Bytes: read-only zero-copy `ByteArray` ↔ `String`, growable byte buffer (MK-01, MK-02) | — | scout |
| [x] | P-334 | `write` on an interface extending `io.Writer`, cast to generic collection, named-parameter function types (MK-08, MK-19, MK-13) | — | major |
| [x] | P-335 | Stdlib gaps over arrays and maps (MK-25, MK-15, MK-14, MK-16, MK-10, MK-09) | — | scout |
| [x] | P-336 | Naming clashes and `@Suppress` targets (MK-07, MK-20, MK-06, MK-21, Q795) | — | scout |
| [x] | P-337 | Readable Go: inline property in `&&`, default inline lambda, top-level `val` temporaries, `getOrPut`, lazy init (MK-27..MK-32) | — | major |
| [x] | P-338 | Investigation: unnecessary allocations, memory-leak patterns, Go smells (`-gcflags=-m`, pprof, ohmyGO audit) in generated Go | P-331, P-332 | research |
| [x] | P-356 | `"$x"` of a nullable value does not box: `rt.Str` without `fmt.Sprint` (P-338 finding) | P-338 | drone |
| [x] | P-357 | rt resource hygiene: one `http.Client`, popped deferred closures released, `Group` without `Wait` (P-338 finding) | P-338 | drone |
| [x] | P-358 | Escape regression guard: `.escape` pins for the rt helpers, per-project baseline of the escape report (P-338 recommendation) | P-338, P-331 | drone |
| [x] | P-339 | **Silently wrong.** A local named like the receiver in an inline receiver lambda hides the receiver (Q794) | — | major |
| [x] | P-340 | **Silently wrong.** A nil slice from a Go function becomes `null` in a nullable place (Q793) | P-325 | major |
| [x] | P-341 | **Silently wrong.** A Go `(n, error)` call drops `n` when the error is set (`gzip` `Read` → `(11, EOF)`, Q798) | P-329 | major |
| [x] | P-342 | A thrown `GoError` in a Go `func(...) error` lambda is its Go error (`rt.Caught`, Q796 owner decision: unwrap) | P-329 | major |
| [x] | P-343 | **Silently wrong.** A null nullable collection given to `Any?` is a typed nil, not null (Q806) | P-340 | major |
| [x] | P-344 | Codegen from goktmark GM-07: `ArrayList` field as `[]T`, plain type assertion after `is`, `maxOf` as Go `max` (MK-33) | — | major |
| [x] | P-345 | A Kotlin call through a Kotlin interface that extends a Go interface skips the Go bridge (MK-34) | P-334 | major |
| [x] | P-346 | **Silently wrong.** Nil collections inside collections and from Go callbacks: null vs empty (Q809, Q799) | P-343 | major |
| [x] | P-347 | **Blocks goktmark.** Value classes with several properties are Go struct values (ADR-0055 phase 1, MK-04; 0.10.x) | P-332 | major |
| [x] | P-348 | A nullable struct value class is `rt.Opt[T]`, not a box (ADR-0055 phase 2; 0.10.x) | P-347 | major |
| [x] | P-349 | `Pair` / `Triple` results of non-inline functions are Go multiple results (ADR-0055 phase 3, MK-22; 0.11.0) | P-332, P-331 | major |
| [-] | P-350 | Go structs held by value: `time.Time` and other immutable Go value types (ADR-0055 phase 4, Q790; 0.11.0) | P-332, P-310 | research → major |
| [x] | P-351 | **Silently wrong.** An assignment to a `var` `when` subject inside an `is` branch writes the type-switch binding (Q820) | — | major |
| [x] | P-352 | `is Number` / `as Number` on `Any` is unsupported | — | major |
| [x] | P-353 | **Silently wrong.** Constants lose their Go type where Kotlin's type is `Comparable<*>` (Q826) | — | drone |
| [x] | P-354 | **Silently wrong.** `is` / `as` of a Kotlin interface with the Go method set of another type is structural (Q834) | — | major |
| [x] | P-355 | **Silently wrong.** An enum entry argument with an effect runs once per read of its parameter (Q843) | P-323 | major |
| [x] | P-359 | Enum initialisation leftovers: impure body initialisers per entry (**silently wrong**), lambda argument with `try` (crash), table-only init cycles (Q848, Q849, Q842) | P-355 | major |
| [x] | P-360 | **Silently wrong.** `println` / templates of a nullable Go struct print Go's `<nil>` (Q840) | — | drone |
| [x] | P-361 | **Probably silently wrong.** `x is Box<*>` tests the structural erased `BoxAny` interface (Q844) | P-354 | major |
| [x] | P-362 | A reified `x is T` folded to a constant leaves an unused temporary: Go does not compile (Q862) | — | drone |
| [x] | P-363 | `@Throws` functions with a `Pair` / `Triple` result as `(A, B, error)` (P-349 follow-up; keeps `(*rt.Pair, error)` until then) | P-349 | major |
| [x] | P-364 | **Silently wrong.** A bound reference to an `rt.Opt` member (`next()::find`, a `var` receiver) evaluates the receiver at every call (Q863) | P-348, P-349 | drone |
| [x] | P-365 | `ByteBuilder?` does not compile (goktmark MK-36) | P-333 | drone |
| [x] | P-366 | Destructuring a Pair result through `var` / `if` makes `rt.MakePair` (goktmark MK-37) | P-349 | major |
| [x] | P-367 | Private SCREAMING_CASE constants are `mAX_CHILD_RUNE_SCAN` in Go | — | drone |
| [x] | P-368 | goktmark is 0.81x / 0.73x goldmark's MB/s at equal allocations: CPU profile, ticket the causes | — | scout |
| [x] | P-369 | `rt.As` / `Is` / `AsOrNil` are not inlinable and use the uncached assertion path: emit `x.(T)` (P-368, 3-4 % CPU) | P-368 | drone |
| [x] | P-370 | A smart cast in an `if` with an `else` re-asserts the type at every use (P-368, 1.5-3 % CPU) | P-368, P-344 | drone |
| [x] | P-371 | `x!!` of an interface value calls `rt.NotNil` (`any`, `reflect`): a nil compare (P-368, 2-2.5 % CPU) | P-368 | drone |
| [x] | P-372 | `rt.Must` / `Check` cost 86 and are not inlined (P-368, 1 % CPU) | P-368 | drone |
| [x] | P-373 | The `Write(p) (int, error)` bridge of a Kotlin member: no closure, `defer rt.CatchGo(&err)` (P-368, 0.5-1 % CPU) | P-368 | drone |
| [x] | P-374 | A nullable multi-field value class result as `(V, bool)` instead of `rt.Opt[V]` (P-368, 1-1.5 % CPU, measure first) | P-368, P-349 | major |
| [x] | P-375 | The Kotlin twin of a Go method with several values (`ReadRune_`) returns `*rt.Pair`: Go results (Q868, decided in P-366) | P-349, P-345 | major |
| [x] | P-376 | `GoSumCompletionTest` needs `rt v0.7.0-alpha` in the local Go module cache: serve rt from a `file://` proxy built from the checkout (hermetic, survives version bumps) | P-264 | scout |
| [x] | P-377 | `is` / `as` / `as?` to a Kotlin interface still call `runtime.assertE2I2`: site assertion (Q880) | P-369 | major |
| [x] | P-378 | Smart cast of another object's stable `val` property re-asserts at each use (Q881) | P-370 | major |
| [x] | P-379 | Profile-guided optimisation: `default.pgo` for gokt programs (measure on goktmark first) | — | research → scout |
| [x] | P-380 | Fixed-size arrays: a never-resized `val` lookup table as a Go array `[256]bool` (ADR-0056 accepted 2026-12-18) | — | major |
| [x] | P-381 | Loops and slice fields in a shape Go's bounds-check elimination understands (check_bce first) | — | research → major |
| [x] | P-382 | Audit: `ByteArray` / `String` stdlib operations lower to Go `bytes` / `strings` (SIMD) | — | scout |
| [-] | P-383 | Non-null `ByteArray` parameter nil prologue: drop or shrink (measure first) | owner | research → major |
| [x] | P-388 | `e.err == eof` of a caught `GoError` is never true (Q776, silently wrong; before beta) | — | major |
| [x] | P-389 | Research: closed-world `gokt build --prod` (static devirtualisation, with or instead of PGO) | P-379, P-198d | research |
| [x] | P-390 | Cross-package default that calls a private `inline fun` fails (Q907; before beta) | — | major |
| [x] | P-391 | Star projection of a generic class from another package: internal error (Q913; before beta) | — | major |
| [x] | P-392 | Safe cast of a constant upcast to `Any` is a type assertion on an untyped constant (Q925; before beta) | — | major |
| [x] | P-393 | Constant of a non-default type written into an `Any` collection element keeps its Kotlin type (Q940; before beta) | P-392 | major |
| [x] | P-394 | Typed non-interface argument where a Go generic infers `any` (Q945; before beta) | P-393 | major |
| [x] | P-395 | stdlib: `MutableMap.putIfAbsent`, `Map.containsValue`, `MutableSet` `+=` | — | drone |
| [x] | P-396 | Type-argument evidence of a generic `suspend` call read one argument off (Q950; verify, before beta) | P-394 | major |
| [x] | P-397 | Hint for a library that uses a library it does not list (Q932) | P-198f | scout |
| [x] | P-398 | Research: gokt-realword p99 tail about 2x the Go reference on list and detail reads | — | research |
| [x] | P-399 | `ptr(v)` of a bound Go struct variable is a `**T` (extra allocations in `Scan`) | — | major (design check first) |
| [x] | P-400 | `queryValue<Time>` of a NULL column returns a nil non-null `Time` (Q980; before beta) | P-399 | scout |
| [x] | P-401 | Closed world under `--prod`: single-implementation calls as direct calls (ADR-0057; after the next release, owner 2026-12-19) | P-379 | major |
| [x] | P-402 | NaN ordering of `MutableList<Double>` sort / sortDescending / sortedBy / maxOrNull (Q497; before beta) | — | scout |
| [x] | P-403 | `decodeToString()` of malformed UTF-8 replaces with U+FFFD (Q745; before beta) | — | scout |
| [x] | P-404 | `GoError` passed to a Go `any` parameter is the Go error, not the rt wrapper (Q797; before beta) | — | major |
| [x] | P-405 | Generic `==` of a null and an empty list element (Q822; before beta) | — | major |
| [x] | P-406 | `Double` / `Float` `toByte()` / `toShort()` of NaN and out-of-range values (Q827; before beta) | — | scout |
| [x] | P-407 | `db.readTransaction { }` (read-only transaction) and a warning for a transaction with a single statement | — | major |
| [x] | P-408 | `a.compareTo(b) > 0` of `Double` / `Float` is an IEEE comparison, not Kotlin's total order (before beta) | — | major |
| [x] | P-409 | Go-interface `is` / `as` on a caught `Throwable` also tests the wrapped Go error (Q841; before beta) | — | major |
| [x] | P-410 | Readable Go names: no `label_` field, no false renames, receiver vs parameter, zero-value literals, `url` (Q599, Q607, Q705, Q710, Q867; before beta) | — | major |
| [x] | P-411 | `@JvmInline` accepted as a no-op (Q801; before beta) | — | drone |
| [x] | P-412 | Nil prologue for exported functions with a collection / array parameter (Q903; before beta) | — | scout |
| [x] | P-413 | GoError wrapper's `Error()` is the Go error's text, so an `Any` holding it prints as Go expects (Q1015) | P-404 | scout |
| [x] | P-414 | Build failures: generic `T?` of ByteArray, mixed-type `when` temporary, enum entry bodies, `runCatching` of Unit (Q589, Q808, Q196, Q1022) | — | major |
| [x] | P-415 | Stdlib gaps: `Set.sortedBy`, `replace(Char, Char)`, `replaceFirstChar`, List destructuring, `Double.NaN`, `toList`, `HashMap(capacity)` (Q606, Q610, Q778) | — | drone |
| [x] | P-416 | Text of a null collection inside a generic `T` and of a nil Go element (Q1020, Q1021; before beta) | P-405 | major |
| [x] | P-417 | String order is UTF-8 byte order by design; explicit `compareToUtf16` / code-point helpers (owner 2026-12-19) | — | scout |
| [x] | P-418 | Warning: `!!` of a `flag.*` pointer before `flag.parse()` (Q775) | — | scout |
| [x] | P-419 | ByteArray property of a JSON-tagged class encodes as base64 like Go `[]byte` (Q588 guard) | — | major |
| [x] | P-420 | `gokt test` (`go test ./...`) compiles the library-cache copies and fails (0.14.0 regression; 0.14.1-alpha) | P-198e | scout |
| [x] | P-421 | `ByteArray.toGoString()`: explicit raw `string(b)` without U+FFFD replacement (goktmark URLEscape after P-403) | P-403 | drone |
| [x] | P-422 | Follow-ups: `String::length`, `kotlin.jvm` default import + no-op Jvm annotations, `CharSequence.toString()`, doctor stub check (Q1045, Q1047, Q1048, Q1049) | P-411, P-415 | scout |
| [x] | P-423 | `String.compareTo` as a value follows the Go order too (Q1050) | P-417 | scout |
| [x] | P-424 | Go builtin names (`max`, `min`, `clear`, ...) always escaped; `zeroValue` of a read-only collection is the empty value (Q1075, Q1076) | P-410 | scout |
| [x] | P-425 | `for` over a `listOf(...)` literal with a temporary and a nested collection literal compiles to `range true` (EV-011) | — | major |
| [x] | P-426 | `gokt build` reports generated Go that does not compile instead of exiting 0 (EV-011 follow-up) | P-425 | scout |
| [x] | P-427 | `for (x in floatArray)` / `DoubleArray` / `BooleanArray` (and the other primitive arrays) iterate as documented (EV-010) | — | scout |
| [x] | P-428 | A `vararg` that is not the last parameter is a Go slice parameter in place (EV-005) | — | major |
| [x] | P-429 | Go result conversions: `map[string]Struct`, unsigned-int slices, generic type aliases (EV-008, EV-009, EV-002) | — | scout |
| [x] | P-430 | Companion objects of interfaces and enum classes (EV-003, EV-007) | — | scout |
| [x] | P-431 | Binder lowerCamel keeps an initialism with trailing digits as one word: `RGBA8` is `rgba8` (EV-001) | — | drone |
| [x] | P-432 | `StringBuilder.append` of `Long`, `Double`, `Float`, `Boolean`, `Any?`, `CharSequence?` (EV-006) | — | drone |
| [x] | P-433 | A Go value with `String() string` in a string template calls it (EV-012, Q598) | — | drone |
| [-] | P-434 | Go struct parameters and results stay values in overrides of Go interface methods (EV-013); won't fix (owner, 2026-12-21, CHANGELOG) | — | major |
| [x] | P-435 | IDE stubs for the Go modules that go.mod requires (root + first-level packages), before any import (owner, for 0.16.0) | — | scout |
| [x] | P-436 | IntelliJ plugin: goktSync + stub VFS refresh when go.mod, gokt.yaml or an `import go.` line changes, no sync or cache invalidation needed (owner, for 0.16.0) | P-435 | scout |
| [x] | P-437 | Stdlib gaps from eva: `abs(Float)` + Float math, `String.toFloat()`/`toFloatOrNull()`, `String.indices`, `trim { }`, `lastIndexOf(Char, Int)` (EV-015, EV-017, EV-019) | — | drone |
| [x] | P-438 | `kotlin.test` `assertSame` / `assertNotSame` (EV-016) | — | drone |
| [x] | P-439 | `toDouble()` / `toDoubleOrNull()` beyond the Double range is ±Infinity / 0.0 as in Kotlin, not an error (P-437 follow-up) | P-437 | drone |
| [x] | P-440 | `IntRange.first` / `last` / `isEmpty()` of a local range `val` (owner: local vals only; other range values keep a clear error) | — | major |
| [x] | P-384 | `x as I` between unrelated interfaces as the site assertion (P-377 follow-up; goktmark `allReject`) | P-377 | major |
| [x] | P-385 | `val (_, _) = g.readRune()` of a Go call with an `error` left an unused `_t1` (Q884) | — | drone |
| [x] | P-386 | Narrowing `is` / smart cast / type switch between interfaces with conflicting Go methods fails `go vet` (Q886) | P-384 | major |
| [x] | P-387 | Private property of an open class read through another instance fails `go build` (Q888) | — | major |

## Broker demo findings (nats-gokt `NG-`, gokt-mqqt `MQ-`, `../../gokotlin/nats-gokt`, `../../gokotlin/gokt-mqqt`, on v0.17.0-alpha, 2026-12-23)

Priority order = table order: silently wrong first, then the blocker, then generated Go that fails the type check. Design question MQ-009 is Q1127.

| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | P-455 | **Silently wrong.** `val r = s.m.getOrPut(k) { v }` on a nil Go map field writes into a map that nobody has (other writes panic) (found in P-452) | — | scout |
| [x] | P-460 | **Silently wrong.** `==`, `contains`, `indexOf` on a Go slice field of structs compare fresh copies: never equal (noticed in P-452) | P-443, P-452 | major |
| [x] | P-461 | **Silently wrong.** A function value in a list is never equal to itself: `==`, `contains`, `indexOf`, `remove` (noticed in P-460, confirmed) | — | scout |
| [x] | P-462 | **Silently wrong.** A null function value stored in an `Any?` is not `null` (noticed in P-461, confirmed; after 0.18.0-alpha) | P-461 | scout, then major (owner, 2026-12-24) |
| [x] | P-463 | Readable Go: a close in `finally` of a value that the binding declares non-null is `defer x.Close()` (found in the 0.18.0-alpha gate) | P-451 | scout |
| [x] | P-464 | IntelliJ plugin: one Gradle run and one re-import per build after a sync, limited by the available memory (44 daemons at once, owner report) | P-101, P-436 | sentinel |
| [x] | P-465 | IntelliJ plugin: highlighting and completion for a gokt project without a Gradle build (`.genki/`), nothing written into it (owner request); checked by the owner 2026-12-27 | P-464, P-435, P-223 | research, then scout |
| [x] | P-466 | **Silently wrong.** `list + args` of a `vararg` adds the array as one element (nats-gokt NG-018, confirmed); `assertContains` | — | scout |
| [x] | P-467 | **Silently wrong.** `getOrPut` keeps a null value where Kotlin puts the default (found in the smell analysis, confirmed) | P-452, P-455 | scout |
| [x] | P-468 | `compareBy` / `thenBy` compare typed keys (sort of 200: 3972 → 1 allocations) (smell analysis A1) | — | scout |
| [x] | P-469 | `joinToString` in linear time: `strings.Join` / `strings.Builder` (A2) | — | scout |
| [x] | P-470 | Enums: `ValueOf` through the name table, constant entry arguments in the tables (B2, B3) | — | scout |
| [x] | P-471 | Value class constructors and nullable results in loops inline in Go (A4, A5) | — | scout |
| [x] | P-472 | Data classes: typed and shorter `equals` / `hashCode` (A3, B1) | P-444 | major |
| [x] | P-473 | Readable Go: temporaries that are read once (C1, C6) | P-450 | major |
| [x] | P-474 | `coerceIn` with `min > max` throws `IllegalArgumentException` as in Kotlin (owner decision 2026-12-24; behaviour change) | — | scout |
| [x] | P-475 | **Silently wrong.** Equality of boxed values: `Double?` properties, `List<Id?>` (Q1160, Q1161, Q1163) | P-472 | scout |
| [x] | P-476 | **Silently wrong.** Evaluation order: a field read before an earlier call, a value changed through `ptr` (Q1170, Q1172) | P-473 | major |
| [x] | P-477 | **Memory.** `MutableList.clear()` keeps the removed elements reachable (EV-022); `kotlin.math.acos` (EV-023) | — | scout |
| [x] | P-478 | `var v = m["a"]; v = m["b"]!!` generates Go that does not compile (Q1190) | P-476 | scout |
| [x] | P-479 | Constant expressions that Go rejects (overflow, narrowing, division by zero, slice bounds, shifts) | P-476 | scout |
| [x] | P-480 | Members of generic classes and overriding properties whose Go types do not match | P-476 | major |
| [x] | P-481 | **Silently wrong.** Equality of lists, sets and maps with different static element types | P-476 | major |
| [x] | P-482 | **Silently wrong.** An integer division by zero fails after the later calls of the argument list | P-476 | scout |
| [x] | P-483 | Go of `@file:GoBuild` variants that does not build on the other platform | P-476 | scout |
| [x] | P-484 | **Silently wrong.** Stdlib functions accept arguments that Kotlin rejects (`take(-1)`, `padStart(-1)`; Q1210) | P-474, P-479 | scout |
| [x] | P-485 | **Silently wrong.** `println(4.9E-324)` prints `5.0E-324` (Q1211) | — | scout |
| [x] | P-486 | An array held in an `Any` is compared by its elements (Q1221): accepted by the owner, documented | P-481 | major |
| [x] | P-487 | Override for one type argument of a member with `T?` (`Source<Int>`, `next(): Int?`; Q1222) compiles | P-480 | major |
| [x] | P-488 | Constants of an inlined call that Go does not compile (`nil == nil`, an unread temporary; Q1230, Q1231) | P-484 | scout |
| [x] | P-489 | **Silently wrong.** `println` of a null value of mixed branches (`println(if (c) anInt else aString)`) prints `<nil>` (found by P-487) | — | scout |
| [x] | P-490 | `==` of two `Short?` / `Byte?` is Go that does not compile (found by P-487) | — | scout |
| [x] | P-491 | `T?` in the lambda of a `fun interface`, for a function type argument and read next to a `List<T?>` compile (found by P-487) | P-487 | major |
| [x] | P-492 | An override with a `vararg` of a member of a generic supertype compiles (found by P-487) | P-480 | scout |
| [x] | P-493 | A gokt that is newer than the `rt` in `go.mod` says so, instead of an internal compiler error (GK-130) | — | scout |
| [x] | P-494 | `assertNull` of a nullable `Chan` does not compile (NG-022) | — | scout |
| [x] | P-495 | **Silently wrong.** `1f / 3` of constants is a `Double` in an `Any` (`println`), `"abc".lastIndexOf("")` | — | scout |
| [x] | P-496 | Go that does not compile: `Boolean` in `sorted` / `max`, `Nothing` in `runCatching`, `withIndex()` of a sequence; `MutableSet.addAll` result (**silently wrong**) | — | scout |
| [x] | P-497 | One set of collection functions for lists, sets, map views and ranges (`setOf(1).first()`, `map.keys.joinToString()`, `(1..5).fold`) | P-496 | major |
| [x] | P-498 | Missing reading functions of `List` and `Sequence` (`elementAt`, `singleOrNull`, `zipWithNext`, `scan`, `groupingBy`, `distinctBy`, `toMap`, `joinToString(limit)`, ...) | P-497 | scout |
| [x] | P-499 | Changing collections: `removeFirst`, `reverse`, `putAll`, `map += pair`, `merge`, iterator `remove`, `ArrayDeque` (MQ-022) | P-497 | scout |
| [x] | P-500 | `String` functions: characters (`map`, `filter`, `getOrNull`, `firstOrNull`, `chunked`, ...), `ignoreCase`, `split(limit)`, ranges, `toBoolean`, `isNullOrEmpty` | P-497, P-516 | scout |
| [x] | P-501 | `StringBuilder` (`insert`, `delete`, `reverse`, `sb[i]`) and `Char` (`digitToInt`, `'a' + "b"`, `Char(97)`) (Q1102) | — | scout |
| [x] | P-502 | Comparators: `naturalOrder`, `reverseOrder`, `nullsFirst`, `compareBy(a, b)`, `maxWith`, a nullable key of `sortedBy` | — | scout |
| [x] | P-503 | Numbers (`roundToInt`, `absoluteValue`, `mod`, `coerceIn(range)`), `kotlin.random`, functions of `IntArray` and the other arrays (Q664, Q592) | P-497 | scout |
| [x] | P-504 | `String.format` with a constant format, translated at compile time (ADR-0063) | — | scout |
| [x] | P-505 | `sequence { yield(x) }` on Go's `iter.Seq` (without `iterator { }`) | — | major |
| [x] | P-506 | `LinkedHashMap` / `linkedMapOf` / `LinkedHashSet` keep insertion order, as types of their own (ADR-0060) | P-497 | major |
| [x] | P-507 | **Silently wrong.** `o.f(*arr)` changes `arr` when an override (or an inherited body) writes to its `vararg` (found by P-492) | P-492 | scout |
| [x] | P-508 | **Silently wrong.** A function `var` converted to a wider function type follows later assignments (found by P-491) | — | scout |
| [x] | P-509 | A lambda as a `fun interface` whose method has a `vararg`: Go that does not compile (found by P-491) | P-491 | scout |
| [x] | P-510 | `class Z<A> : P<A?>`: Go that does not compile; `Z<Int?>` is required (ADR-0021, amendments) | P-491 | major |
| [x] | P-511 | `Sequence<Int>` as a `Sequence<Any>` by a lazy adapter (ADR-0023) | P-508 | scout |
| [x] | P-512 | **Silently wrong.** A null `Chan` given to `Any?` or a type parameter is not null and prints `<nil>` (found by P-494) | P-494 | scout |
| [x] | P-513 | `x in list` with a nullable `x` is rejected (found by P-490) | — | scout |
| [x] | P-514 | Kotlin 2.5: move the pinned compiler (spike first; later task, owner) | text ADR | major |
| [x] | P-515 | `Regex` on Go's `regexp`, RE2 syntax (ADR-0062) | — | scout |
| [x] | P-516 | **Breaking.** `take` / `drop` / `takeLast` / `dropLast` of a `String` count characters, with a warning for `take(indexOf(x))`; `count()` (ADR-0061) | P-495 | scout |
| [x] | P-517 | `toCodePoints()` as a `List<Char>`, `concatToString()` (ADR-0061) | — | scout |
| [x] | P-518 | `CodePoint` and the names of `kotlin.text.unicode` (ADR-0061; probe first) | P-517 | scout |
| [x] | P-519 | `utf16Length()` and UTF-16 offsets (ADR-0061) | — | drone |
| [x] | P-520 | Graphemes with own tables, `rt/grapheme` (ADR-0061; last of the text tickets) | P-516 | major |
| [x] | P-521 | **Silently wrong.** A `vararg` function that only reads sees a write to the spread array through another name during the call (found by P-507) | P-507 | scout |
| [x] | P-540 | **Go interop.** A Go class of one module as a Go interface of another (`canvas.Render(dc.RenderTarget())`); a Go named integer as a map key (gokt-physics PH-010, PH-011) | — | major |
| [x] | P-541 | `select` as an expression, `trySend` / `tryReceive`, `1.2.seconds` (PH-008, PH-009) | — | scout |
| [x] | P-542 | Readable Go: names of `Double` constants, hexadecimal literals, zero fields, `repeat(CONST)` (PH-002, 003, 018, 024, 027) | — | scout |
| [x] | P-543 | Readable Go: unnecessary temporaries, `_ = x` leftovers, `defer close(ch)` (PH-004, 005, 013, 019, 021) | P-496 | major |
| [x] | P-544 | Names of builder functions: `scene { }` beside `class Scene` is `BuildScene`, `cannon { }` beside a property is `WithCannon` (PH-012, decided) | — | scout |
| [x] | P-545 | A property that holds the pair of `withCancel()`: Go that does not compile; `-duration`; `f?.let { it() } ?: other()` (gokt-physics PH-032..034) | — | scout |
| [x] | P-546 | Readable Go: a Go struct in a local that is only read stays a value, no `rt.Ptr` (gokt-physics PH-022) | P-543 | major |
| [x] | P-547 | Comments inside a function body reach the Go (PH-020), probe first | P-543 | scout |
| [x] | P-550 | An anonymous object in a generic function or class that uses its type parameter, `object : P<T>` (a diagnostic since P-510) | P-510 | major |
| [x] | P-551 | A default argument of a generic declaration that needs its type parameter in Go (`z: P<B> = Z(xs)`): Go that does not compile | — | scout |
| [x] | P-570 | A Go interface as the bound of a type parameter (`<T : go.io.Reader>`): Go that does not compile (found by P-540) | P-540 | scout |
| [x] | P-571 | Make a defined Go string or bool in Kotlin (`Name("a")`), print one without `String()` in a template (found by P-540) | P-540 | scout |
| [x] | P-572 | **Silently wrong.** A constant key after a variable key in a map literal loses its value when both are equal: `mapOf(k to "x", 1 to "y")[1]` (found by P-540) | P-540 | scout |
| [x] | P-560 | `list.addAll(set)` on a `MutableList` (0.20.0-alpha) | P-499 | scout |
| [x] | P-610 | Leftovers of P-503 / P-500 / P-531: in-place sorting and `isSorted` of arrays, three readability points (0.20.0-alpha) | P-503 | scout |
| [x] | P-580 | An anonymous object whose type is inferred as a type argument, `List(2) { object : P { .. } }`: a message about compiler internals (found by P-550) | P-550 | major |
| [x] | P-581 | An anonymous object in a default argument that reads a parameter or `this` (a diagnostic since P-550) | P-550, P-551 | major |
| [x] | P-582 | **Silently wrong.** `x as T?` in a declaration that uses `T?` as a type argument throws for a `String` or an `Int` (found by P-550) | P-510 | scout |
| [x] | P-583 | `a > b` with a `b: T?` that a null test narrowed: Go that does not compile (found by P-550) | — | scout |
| [x] | P-584 | `class Twice(val r: Reader) : Reader by r` with a Go interface is an error about `@GoName` (review of P-570) | — | major |
| [x] | P-585 | `q.copy(a = 1)` of a `q: Q<Int>` with a `var b: T?`: Go that does not compile, a regression of P-551 (golden run of 7e8095d5) | P-551 | major |
| [x] | P-586 | **Silently wrong.** `n + o.next()` where an anonymous object changes the `var n`: Go reads `n` after the call (found by P-580) | P-476 | scout |
| [x] | P-587 | `xs += b` with a narrowed `b: S?`, `S : T`, and an `S?` returned as a `T?`: Go that does not compile (found by P-583) | P-583 | scout |
| [x] | P-620 | A `Map<String, S>`, `Iterable<S>`, `Array<S>`, `List<List<S>>` or class with `out` where one of `T` is expected, `S : T`: Go that does not compile (found by P-587) | P-587 | major |
| [x] | P-621 | `count()`, `any()`, `none()` of a map without a predicate; `for (e in map)` (found by P-506) | P-506 | scout |
| [x] | P-630 | `it.value` of the entry of a map lambda (`m.forEach { e -> }`) does not follow a write of its key in the lambda (found by P-621) | P-621 | scout |
| [x] | P-631 | `maxBy` / `minBy` of a single element calls the selector, Kotlin does not (found by P-630): by design, documented (owner 2026-12-26) | — | drone |
| [x] | P-640 | Warnings about parameter names in generated binding files (found by the trial build of gokt-mqqt) | P-540 | sentinel |
| [x] | P-641 | The IDE reports errors in the stdlib and in binding files | P-499, P-540 | sentinel |
| [x] | P-642 | `zip` is not `infix` (found by gokt-gg) | — | drone |
| [x] | P-643 | A Go function with a pointer to a type alias is left out of the binding (found by gokt-gg) | — | major |
| [x] | P-644 | `V::dot` and `v::dot` of a value class (found by gokt-gg) | — | major |
| [x] | P-645 | Small findings of the math showcases ray-trace and 3d-transform | — | scout |
| [x] | P-646 | Two `gokt` processes that fetch the compiler at the same time break each other (found after the release of 0.20.0-alpha) | — | scout |
| [x] | P-647 | `ch.trySend(v)` / `ch.tryReceive()` as a statement: Go that does not compile (gokt-physics PH-035) | P-541 | scout |
| [x] | P-648 | A list of `Unit` (`xs.map { println(it) }`): support or a message that names the cause (found by gokt-physics) | — | research → major |
| [x] | P-649 | **Silently wrong.** `x is NetError` of a type parameter is false for a caught Go error; `a until b` with the smallest number in `b` is not empty (Q1055, Q1125) | P-409, P-440 | major |
| [x] | P-650 | **Silently wrong.** `==` of a type parameter that is a `Double` is Go's `==`: `eq(Double.NaN, Double.NaN)` is false, true in Kotlin (0.21.0-alpha) | — | major |
| [x] | P-651 | `ch?.trySend(v)` / `n?.tryReceive()` on a nullable channel is an "unsupported: implicit cast" diagnostic (0.21.0-alpha) | — | scout |
| [x] | P-652 | `isSorted*` and `allEqual*` of `Iterable` and `Sequence` do not exist (0.21.0-alpha) | P-610 | drone |
| [x] | P-653 | IntelliJ plugin: a change in a gokt directory without a Gradle build (`.genki/go.mod`, imports) starts `goktSync` there (0.21.0-alpha) | P-436, P-464 | scout |
| [x] | P-660 | A type of an internal package that an alias exports has no members and no values (`FormatRGBA8`, `ImageBuf.Width` of gg; found by P-643; 0.21.0-alpha) | P-643 | major |
| [x] | P-661 | Callable references that are still a diagnostic: bound extensions, companion members, constructors, `::limit` (found by P-644; 0.21.0-alpha) | P-644 | major |
| [x] | P-662 | A lambda or function without a value for a `() -> T`, `==` / `toString()` / `arrayOf` of `Unit`; `Unit?` and a map of `Unit` are won't fix (found by P-648; 0.21.0-alpha) | P-648 | research and ADR → major |
| [x] | P-663 | `a is Double` in an inline function whose `T` is a primitive: refused, or `true && true` in Go (found by P-650; 0.21.0-alpha) | P-650 | scout |
| [x] | P-664 | **Silently wrong.** `sorted()` of an `Array<Double>` or a sequence with NaN, `min()` with NaN or two zeros (found by P-650; 0.21.0-alpha) | P-650 | scout |
| [x] | P-665 | Missing: `maxOf(1f, 2f, 3f)`, `maxOf { }` with a `Float`, `compareValuesBy` (found by P-650; 0.21.0-alpha) | — | drone |
| [x] | P-666 | **Silently wrong.** A read of a `lateinit` local whose value is not used does not throw (found by P-663; 0.21.0-alpha) | — | drone |
| [x] | P-667 | `val a = ::top; a == null` is Go that does not compile (`declared and not used`; found by P-663; 0.21.0-alpha) | — | drone |
| [x] | P-668 | Refused in an inlined body: `x is List<*>` of an `ArrayDeque`, `x is CharSequence` of a `StringBuilder`, `x is Array<String>` of an `Array<Int>` (found by P-663; 0.21.0-alpha) | P-663 | scout |
| [x] | P-669 | Missing: `maxOf { }` with a `String` or another `Comparable`, `maxOf(1, 2, 3, 4)`, `maxOf("a", "b", "c")` (found by P-665; 0.21.0-alpha) | P-665 | drone |
| [x] | P-670 | `go mod tidy` before the first build: the type check warns that `rt` cannot be imported (GG-013, from P-645) | — | scout |
| [x] | P-671 | An object argument of an `inline fun` that the body reads is initialised at the first read, not at the call (Q1420) | — | scout |
| [x] | P-672 | Refused: `arr.iterator()`, `arr.withIndex()` as a value, `xs?.indices` of a nullable list or array (Q1421) | — | scout |
| [x] | P-673 | `xs?.indices` is refused: a range that may be null, ranges as Go values (Q1422) | — | major |
| [x] | P-674 | `for (x in iterator)` and `Iterator.asSequence()` are missing (Q1423) | — | scout |
| [x] | P-675 | A companion used as a value (`take(H)`, `va(H)`) is not initialised: silently wrong (Q1424) | — | scout |
| [x] | P-680 | Valid Kotlin that is refused: an enum entry for an unread inline parameter, `xs as Any?` of a `List?`, `x?.isEmpty()` of an `Array?` (Q667, Q810, Q1241) | — | scout |
| [x] | P-681 | A top-level name of a test file renames receivers of the main code under `gokt test` (found in the review of P-645) | P-336 | scout |
| [x] | P-682 | `gokt bind --out <dir>` (part a of P-465; ADR-0067) | — | scout |
| [x] | P-683 | IntelliJ plugin: a module for a gokt project without Gradle (part b of P-465; ADR-0067) | P-682 | major |
| [x] | P-654 | A companion of a library of `dependencies:` used as a value is not initialised: silently wrong | P-675 | scout |
| [x] | P-684 | IntelliJ plugin: refresh of a module without Gradle (part c of P-465; ADR-0067) | P-683, P-653 | scout |
| [x] | P-685 | IntelliJ plugin without Gradle: icons, documentation, owner check (part d of P-465; ADR-0067); checked by the owner 2026-12-27 | P-684 | scout |
| [x] | P-690 | `goldenTest` and `goldenProdTest` over several processes (owner) | S0-06, P-401 | sentinel |
| [x] | P-691 | `o?.size` and `o ?: return` of an `Array<T>?` that is already smart-cast are refused (`operator EQEQ on kotlin.Array`; found by P-673; 0.21.0-alpha) | — | scout |
| [x] | P-692 | **Silently wrong.** `"$xs ${xs.add(2)}"`: the text of a collection is made after a later part has changed it (found by P-673; 0.21.0-alpha) | — | major |
| [x] | P-693 | **Silently wrong.** A `toString` that writes something, behind an interface or `Any`, runs after a later `if` of the template (left by P-692; 0.21.0-alpha) | P-692 | scout |
| [x] | P-694 | `"${i.set(8)}"`: a `Unit` member as a value (compiles since P-662); `list.add(index, element)` as a value was `true` (0.21.0-alpha) | — | scout |
| [x] | P-695 | `a() && b()` as a statement is refused (`when with origin ANDAND`; found by P-666; 0.21.0-alpha) | — | drone |
| [x] | P-696 | A class that implements `Cmd<Unit>` (`override fun exec()` for `fun exec(): T`) is Go that does not compile where the interface is expected (found by P-662; 0.21.0-alpha) | P-662 | major |
| [x] | P-697 | A class that is `AutoCloseable` and overrides the same `close()` of its own interface is Go that does not compile (`Close_None`; found by P-696; 0.21.0-alpha) | — | scout |
| [x] | P-698 | `use` of an `AutoCloseable`, and `close()` / `compare()` of an interface that only inherits them, are refused (found by P-697; 0.21.0-alpha) | P-697 | scout |
| [x] | P-699 | `override fun iterator(): MyIterator` of an `Iterable` is Go that does not compile where the `Iterable` is expected (found by P-697; 0.21.0-alpha) | — | scout |
| [x] | P-700 | `for` over a `Long` range that ends at `MAX_VALUE` (or `MIN_VALUE`) never ends (found by the triage of P-668; 0.21.0-alpha) | — | scout |
| [x] | P-701 | Go that does not compile: a write of a `lateinit var` of a companion, a call of a `suspend` or bounded function value (found by the triage of P-668; 0.21.0-alpha) | — | scout |
| [x] | P-702 | `first()` of a flow whose body catches `Exception` around `emit` returns the last value (found by the triage of P-668; 0.21.0-alpha) | — | scout |
| [x] | P-703 | Results that differ from the JVM: field initialisers of the default value, a `val` override of an enum entry, `valueOf` of a nested enum, inherited test hooks (found by the triage of P-668; 0.21.0-alpha) | — | major |
| [x] | P-704 | `a == b` with a null `b` does not call the `equals` of `a` (found by P-668; 0.21.0-alpha) | — | scout |
| [x] | P-705 | An enum entry with a `toString` of its own is refused (`member toString has no Go name`, without a position; found by P-693; 0.21.0-alpha) | — | major |
| [x] | P-706 | `override val message: String` in an exception is Go that does not compile (internal error; found by P-693; 0.21.0-alpha) | — | major |
| [x] | P-707 | The text of a nested exception class lacks the outer name (`Deep: d`, JVM `Outer$Deep: d`; found by P-706; 0.21.0-alpha) | — | scout |
| [x] | P-708 | `Result.toString` of a failure ignores the `toString` of the exception (found by P-706; 0.21.0-alpha) | — | scout |
| [x] | P-709 | Enum: `name` as an interface member is an internal error; an entry body cannot read its own `val` (found by P-705; 0.21.0-alpha) | — | scout |
| [x] | P-710 | A flow body that swallows an exception and emits again: operators in between run once more, an exception of the collector is let through (left by P-702; 0.21.0-alpha) | P-702 | major |
| [x] | P-711 | A `@Test` inherited from a superclass does not run for the subclass; one of an abstract class is Go that does not compile (left by P-703; 0.21.0-alpha) | P-703 | scout |
| [x] | P-712 | **Silently wrong.** Elements of a collection compared with null do not reach the program's `equals` (left by P-704; 0.21.0-alpha) | P-704 | scout |
| [x] | P-713 | Go that does not compile: a file that names `StringBuilder` only as a type does not import `strings` (found by P-701; 0.21.0-alpha) | — | drone |
| [x] | P-714 | A range of two integer types (`1..n` with `n: Long`) is refused (found by the review of P-700; 0.21.0-alpha) | — | scout |
| [x] | P-715 | **Silently wrong.** `Result` has no `equals`: `Result.success(1) == Result.success(1)` is false (found by P-712; 0.21.0-alpha) | — | drone |
| [x] | P-716 | **Silently different.** `contains` and `indexOf` of an `Iterable` or `Sequence` ask the wrong side when `equals` is not symmetric (found by P-712; 0.21.0-alpha) | P-712 | scout |
| [x] | P-717 | Go that does not compile: `hashMapOf(k to v)` with keys of a class that has its own `equals` (found by the review of P-712; 0.21.0-alpha) | — | scout |
| [x] | P-718 | `StringBuilder?` is refused (Q866; 0.21.0-alpha) | — | scout |
| [x] | P-719 | `equals`, `hashCode`, sets and `is` of a `StringBuilder` are refused (found by P-718; 0.21.0-alpha) | — | drone |
| [x] | P-720 | Go that does not compile: a type parameter bounded by a stdlib interface (`T : AutoCloseable`) loses its bound (found by the review of P-697; 0.21.0-alpha) | P-697 | scout |
| [x] | P-721 | `r == a..b` of a local range is Go that `go vet` rejects (`redundant and`; found by P-714; 0.21.0-alpha) | — | drone |
| [x] | P-722 | Go that does not compile: an `iterator()` result of a narrower element type or of a stdlib iterator type, used as the `Iterable` (left by P-699; 0.21.0-alpha) | P-699 | scout |
| [x] | P-723 | Go that does not compile: the smart cast of a `var v: Iterator<Number> = It(1)` (`impossible type assertion`; found by P-722; 0.21.0-alpha) | — | scout |
| [x] | P-724 | Go that does not compile: an iterator whose `next()` returns `Nothing`, used as an `Iterator<T>` (found by P-722; 0.21.0-alpha) | — | scout |
| [x] | P-725 | `+` of a `String?` (`e.message + "!"`) is refused (found by the review of P-706; 0.21.0-alpha) | — | scout |
| [x] | P-726 | `super.toString()` in an exception class is refused (found by P-708; 0.21.0-alpha) | — | drone |
| [x] | P-727 | `object X : Exception(..)` is refused, at line 1:1 (found by P-726; 0.21.0-alpha) | — | drone |
| [x] | P-728 | Silently wrong: two instances of a class without fields are `==` / `===` and hash alike (found by P-726; 0.21.0-alpha) | — | scout |
| [x] | P-729 | `===` and a set of a stdlib exception type are refused (found by P-727; 0.21.0-alpha) | — | drone |
| [x] | P-730 | `hashCode()` and `equals` of an exception of the standard library are refused (found by P-715; 0.21.0-alpha) | — | drone |
| [x] | P-731 | **Silently wrong.** `Result<List<E>?>` of `null` equals the one of an empty list (found by P-715; 0.21.0-alpha) | P-715 | drone |
| [x] | P-732 | A `//line` points past the end of the `.kt` file (`map_entry_list_live`; found by P-716; 0.21.0-alpha) | — | scout |
| [x] | P-733 | `Result.success(null)` where a `Result<T?>` is expected is Go that does not type-check (found by P-731; 0.21.0-alpha) | — | drone |
| [-] | P-734 | A type test through `Any` does not see the class behind a view (`rt.WidenIterable`, `rt.WidenIterator`, the Comparator adapter): silently false (found by P-723; 0.21.0-alpha); won't fix (owner, 2026-12-27, CHANGELOG) | — | scout |
| [x] | P-735 | Go that does not compile: `toString()` / `hashCode()` / `equals()` of the result type `Nothing` (found by P-724; 0.21.0-alpha) | — | drone |
| [x] | P-737 | `x is F` of an operand that is statically `F?` is refused (found by P-719; 0.21.0-alpha) | — | drone |
| [-] | P-740 | **Silently wrong.** Two `Box(Unit)` of a generic class are one element of a set (found by P-728; 0.21.0-alpha); won't fix (owner, 2026-12-27, CHANGELOG) | — | drone |
| [x] | P-741 | **Silently wrong.** A generic declaration with a set of `T`, instantiated with a stdlib exception type, ignores the `equals` of an exception class (found by P-729; 0.21.0-alpha) | — | scout |
| [x] | P-742 | **Silently wrong.** `is Comparable<*>` in a `when` is true for every value (found by P-743; 0.21.0-alpha) | — | drone |
| [x] | P-743 | A clear message for a type test or cast that is not supported (ADR-0068; 0.21.0-alpha) | — | scout |
| [x] | P-744 | A `Result` that is passed on as a wider `Result` is Go that does not type-check (found by P-733; 0.21.0-alpha) | P-733 | scout |
| [x] | P-746 | **Silently wrong.** Data that a Go `Read` returns together with `io.EOF` is lost when the stub's parameter is nullable (0.21.0-alpha) | — | scout |
| [x] | P-747 | Messages of `gokt` that mislead: `doctor` with a broken `gokt.yaml`, `path:` of a library, `api-check` (0.21.0-alpha) | — | scout |
| [x] | P-748 | An external test of the `main` package: refused without a position, or accepted against the documentation (0.21.0-alpha) | — | scout |
| [x] | P-749 | `println(e.err)` prints `NumError@<hash>` instead of the text of the Go error (0.21.0-alpha) | — | scout |
| [x] | P-750 | **Silently wrong.** `println(e)` of a `GoError` prints the Go text, not `GoError: ...` (0.21.0-alpha) | — | scout |
| [x] | P-751 | **Silently different.** `fun marshalText(): Array<UByte>?` is called by `encoding/json` by itself (0.21.0-alpha) | — | drone |
| [x] | P-755 | **Silently wrong.** A generic declaration with a set of `T` = `Any` or `Comparable<*>` compares pointers, and panics for lists (found by P-741; 0.21.0-alpha) | — | scout |
| [x] | P-759 | Every commit and every new file empties the binding cache of a development tree (a flaky `CliTest`, slower test runs; 0.21.0-alpha) | — | drone |
| [x] | P-761 | **Silently wrong.** `./gradlew goktRun goktTest` in one call: the tests may not run, and the build is green (0.21.0-alpha) | — | scout |
| [x] | P-764 | A `MutableMap<K, MutableList<V>>` returned as `Map<K, List<V>>`: internal error in a generic function (0.21.0-alpha) | - | scout |
| [x] | P-753 | Docs site: the rest for 0.21.0-alpha (texts of the last tickets, untested rows of the agent reference page) | P-729, P-733, P-735, P-737, P-743, P-746 to P-749 | scout |
| [x] | P-754 | Checks before the release of 0.21.0-alpha (showcases, bench, full gate, release notes, open owner decisions) | all others except P-514 | sentinel |
| [x] | P-756 | **Silently wrong.** A generic key of a `MutableList` compares pointers; of a `Set`, `Map`, array or function it is Go that does not type-check (found by P-755; 0.21.0-alpha) | — | scout |
| [x] | P-757 | **Silently wrong.** Two arrays in an `Any` with the same content are one set element (found by P-755; 0.21.0-alpha); accepted limit (owner, 2026-12-24, P-486, CHANGELOG) | — | scout |
| [x] | P-765 | A generic class made from a `compareBy { }` value: Go that does not type-check (found by P-756; 0.21.0-alpha) | — | scout |
| [x] | P-766 | The message for a data class as a generic key names `*Point`, a class that the program does not have (0.21.0-alpha) | - | drone |
| [x] | P-767 | A generic class made from `m.entries`: Go that does not type-check where another one is made from a list of entries (found by P-765; 0.21.0-alpha) | — | scout |
| [x] | P-768 | An element that needs a conversion to an `Iterable`, an `Iterator` or a tuple of a type parameter is stored as it is: Go that does not type-check (found by P-766; 0.21.0-alpha) | — | major |
| [x] | P-769 | The remaining diagnostics that print `kotlin.…` names, compiler terms or ticket numbers (0.21.0-alpha) | P-766 | scout |
| [x] | P-770 | `AutoCloseable { }` is unsupported; a data class with a `Comparator` property is a diagnostic about `Comparator.hashCode` (0.21.0-alpha) | - | scout |
| [x] | P-771 | A `val` that takes over the result variable of an inlined call (`val q: List<Shape> = m.values.first()`) keeps its narrower Go type: Go that does not type-check, more often with `--prod` (found by P-768; 0.21.0-alpha) | — | major |
| [x] | P-772 | **Silently wrong.** `m.entries + n.entries` is a list: an entry that both have is there twice (found by P-767; 0.21.0-alpha) | P-767 | scout |
| [x] | P-775 | A type parameter bounded by a collection (`T : List<Int>`, `C : Collection<T>`): Go that does not type-check (found by P-767; 0.21.0-alpha) | — | scout |
| [x] | P-776 | `chunked(2) { 5 }` leaves an unused `slices.Clone` (vet); `xs as Iterable<Int>` of a `List<Int>` is refused (found by P-768; 0.21.0-alpha) | — | scout |
| [x] | P-777 | The list or map that an inlined stdlib function fills has the type of the `val` that takes it: no copy for `val a: List<Shape> = xs.map { Sq(it) }`, no diagnostic for `associateWith` (found by P-771; 0.21.0-alpha) | P-771 | major |
| [x] | P-778 | A value held at a wider generic type: a nullable `Map.Entry` and the parameter of an inline function are Go that does not type-check, a `var q: Iterable<Int>` that Kotlin smart-casts back to the `List` panics at run time (found by P-771; 0.21.0-alpha) | — | major |
| [x] | P-779 | `(1..3) as Iterable<Int>` is refused: a range written as the operand of a cast (found by P-776; 0.21.0-alpha) | P-776 | scout |
| [x] | P-780 | A range in a `val r: Iterable<Int>` (or cast to it) refuses `for (i in r)`, `"$r"`, `r == r`, `r.withIndex()` and every read of a nullable one (found by P-779; 0.21.0-alpha) | P-779 | scout |
| [x] | P-781 | A `Box<Sq>` given as a `Box<Shape>` of a program's `class Box<out T>`: Go that does not type-check (found by P-771, Q1481; 0.21.0-alpha) | — | major |
| [x] | P-784 | An `Array<Sq>` given as an `Array<out Shape>` (`f(arrayOf(Sq(3)))`): Go that does not type-check (found by P-781; 0.21.0-alpha) | — | scout |
| [x] | P-785 | `if (c !is IntCell) return` of a `Cell<Any>` with `class IntCell : Cell<Int>`: Go says "impossible type assertion" (found by P-781; 0.21.0-alpha) | P-781 | scout |
| [x] | P-786 | `class AnyCell(k: String) : Cell<Any>(k)`: the super constructor call `initCell(k)` has no type argument, Go that does not type-check (found by P-785; 0.21.0-alpha) | — | drone |
| [x] | P-787 | A failing `produce` leaves its channel open: a consumer in a scope that is not cancelled with it waits for ever, Kotlin closes the channel with the cause (Q273; after 0.21.0-alpha) | — | major |
| [x] | P-788 | A `String?` given to a parameter `T?` with `T` = `Any` (`Box<Any>(k)` of `class Box<T>(val v: T?)`, `show<Any>(k)`): Go that does not type-check, `cannot infer T` of `rt.OptBox` (found by P-786; 0.21.0-alpha) | — | drone |
| [x] | P-789 | A `List`, `Map`, `Lazy` or `ArrayDeque` of `() -> T` in an override with `T` = `Unit` whose interface is used as a type: a diagnostic for every read, an internal error for `Lazy` and `ArrayDeque` (found by P-784) | — | drone |
| [x] | P-790 | **Silently wrong.** `===` of two references to one `ArrayDeque` was always false (found by P-789; 0.21.0-alpha) | P-499 | sentinel |
| [x] | P-791 | The launcher tests leave their temporary directories behind (7048 in `/tmp`, 1840 in `/var/tmp`; after 0.21.0-alpha) | — | scout |
| [x] | P-792 | Showcase: the accept loops of nats-gokt and gokt-mqqt use a full CPU core when the process has no file descriptors left; two scripts are not executable (viability review; after 0.21.0-alpha) | P-514 | scout |
| [ ] | P-793 | `gokotlin.concurrent`: an accept loop with a growing pause after a failure; API proposal first (viability review; after 0.21.0-alpha) | P-792 | scout |
| [x] | P-794 | **Silently different.** A warning for code that relies on a 32-bit `Int`: `h = h * 31 + c.code`, `1 shl 33` (viability review; after 0.21.0-alpha) | P-514 | major |
| [ ] | P-795 | An option that reports collection chains that do not fuse and the call that prevents it (viability review; after 0.21.0-alpha) | P-514 | major |
| [ ] | P-796 | Research, owner decision: `ByteArray` in the Go API of an exported library is `[]int8`; `[]byte` at the boundary or everywhere? (viability review; after 0.21.0-alpha) | P-514 | research |
| [x] | P-797 | Generated programs compared with JVM Kotlin: a runner, a stage of the release rehearsal and a count per release (viability review; after 0.21.0-alpha) | P-514 | major |
| [x] | P-798 | Docs: `"Grüße".uppercase()` is `GRÜßE`, and other letters whose case differs from Kotlin's (viability review; after 0.21.0-alpha) | — | drone |
| [x] | P-799 | Go interop: a named Go slice type with methods (`net.Buffers`) cannot be made from a list (NG-021; after 0.21.0-alpha) | P-514 | major |
| [x] | P-800 | Docs: one page with all silent differences for code that comes from JVM Kotlin, and what is slow (viability review; after 0.21.0-alpha) | P-794, P-798 | drone |
| [x] | P-801 | **Internal error.** `context(l: Log) fun` is Go that does not type-check, the dialect says it is reported (spike of P-514; after 0.21.0-alpha) | P-514 | scout |
| [ ] | P-802 | Kotlin 2.5 value classes: `value object`; `sealed` / `abstract value class` stay refused with a way out (spike of P-514; after 0.21.0-alpha) | P-514 | major |
| [ ] | P-803 | Kotlin 2.5 stdlib: the missing part of `kotlin.text.unicode`, `ifOrNull`, `onTrue`, `TAU` and others (spike of P-514; after 0.21.0-alpha) | P-514 | scout |
| [ ] | P-804 | Kotlin 2.5: switch the new constant evaluation on without wrong values for unsigned numbers and text (spike of P-514; after 0.21.0-alpha) | P-514 | major |
| [x] | P-805 | Diagnostics that recommend `-X` flags gokt does not have (spike of P-514; after 0.21.0-alpha) | P-514 | drone |
| [x] | P-806 | **Silently wrong.** `hashCode()` of a data class is not cut to 32 bits: `D(1.0, 2.0).hashCode()` is 34327232512, Kotlin's is -32505856 (spike of P-514; after 0.21.0-alpha) | P-514 | major |
| [x] | P-807 | `tailrec` is no loop in Go: a depth of 50 million ends in a fatal stack overflow (found by P-514; after 0.21.0-alpha) | P-514 | major |
| [x] | P-808 | `xs.withIndex().forEach { (i, x) -> }` of a `List` is refused (found by P-514; after 0.21.0-alpha) | P-514 | major |
| [x] | P-809 | `gokt test` writes other Go for the main code than `gokt build` (`wood_`, a constant as its value, one more temporary), so a committed `gen/` is changed after a test run (found by P-514; after 0.21.0-alpha) | P-514 | major |
| [x] | P-810 | Support context parameters as ordinary first parameters (owner, 2026-12-29: yes; the spike of P-801 matched the JVM in 34 of 35 programs) | P-801 | major |
| [x] | P-811 | A data class with a `Comparable<Int>` property is refused at `1:1` without a way out (found by P-806; after 0.21.0-alpha) | P-806 | major |
| [x] | P-812 | `IndexedValue(3, "a")` does not compile (found by P-806; after 0.21.0-alpha) | P-808 | major |
| [x] | P-813 | **Silently wrong, endless loop.** A loop variable that hides a name of its source: `for (x in 1..x)` is `for x := 1; x <= x; x++` (found by P-808; also in 0.21.0-alpha) | P-808 | major |
| [x] | P-814 | **Silently wrong.** `s.withIndex()`, `m.values` and other views read a `var` receiver after the arguments ran (found by P-808; also in 0.21.0-alpha) | P-808 | major |
| [x] | P-815 | `withIndex()` of a list is a list and not a lazy `Iterable`: writes during a walk, `==`, `last { }` (found by P-808; also in 0.21.0-alpha) | P-812, P-814 | major |
| [x] | P-816 | **Silently wrong.** A Go method with a pointer receiver on a named slice changes a copy after a smart cast or inside `with`: `if (n != null) n.add(..)` of an `ErrorList?` (found by P-799; also in 0.21.0-alpha) | P-799 | major |
| [x] | P-817 | A warning for a `tailrec` call that makes a lambda, an object or an `Int?` new in each round, with the way out (owner, 2026-12-29) | P-807 | major |
| [x] | P-818 | The nil checks of an exported `tailrec` function run in each round of the loop (0.22.x) | P-807 | major |
| [x] | P-819 | **Accepted by mistake.** An anonymous object or local class in a function that misses an abstract member, overrides a `final` one or hides one without `override` (found by P-810; also in 0.21.0-alpha) | P-810 | major |
| [x] | P-820 | `for (i in a..b)` with an own `operator fun rangeTo` that returns `IntRange` is refused (found by P-810) | — | scout |
| [x] | P-821 | Internal error: `withIndex()` of a `val` that holds a map view, `val vs = m.values; vs.withIndex()` (found by P-814) | P-814 | major |
| [x] | P-822 | `u.indices` of a `String` in a `var` is refused with a message about `rangeTo` (found by P-814) | P-814 | major |
| [x] | P-823 | **Silently random.** In a cancelled coroutine a `send` or `receive` that need not wait fails in half the runs (found by P-787) | P-787 | major |
| [x] | P-824 | `close()` while a sender waits loses its element: won't fix, documented (owner, 2026-12-29; found by P-787) | P-787 | major |
| [x] | P-825 | `ChannelResult` prints `&{0 2}`, and `getOrThrow()` throws another exception than the JVM (found by P-787) | P-787 | scout |
| [x] | P-826 | Internal error: an `internal inline` function that calls a `private` function of its file, used from another package (found by P-819) | P-819 | major |
| [x] | P-827 | Internal error under `gokt test`: a main source that uses a test declaration of its own package (found by P-809) | P-809 | scout |
| [x] | P-828 | `==` of two map entries is refused without a way out (found by P-812) | P-812 | major |
| [x] | P-829 | **The compiler does not end** for nested `map` with `?.let` (found by P-797) | P-797 | major |
| [x] | P-830 | Invalid Go: a result, a variable or a `when` subject that nothing reads (`declared and not used`; found by P-797) | P-797 | major |
| [x] | P-831 | Invalid Go: constants that Go folds itself, `val x: Long = maxOf(1L, 2L)` (found by P-797) | P-797 | major |
| [x] | P-832 | `xs.sumOf { 2 }` and `mapNotNull { null }` are refused: common Kotlin (found by P-797) | P-797 | major |
| [x] | P-833 | Small findings of P-797: `orEmpty` gives a `*string`, `?:` as a condition, two destructuring lambdas, `subList` of an empty list | P-797 | major |
| [x] | P-834 | Golden runs leave every test program in the Go build cache: 62 GB in two days (found by the owner) | - | scout |
| [x] | P-835 | `xs.flatMap { sequenceOf(it) }` is refused: the overload for a `Sequence` is missing (found by P-832) | P-832 | scout |
| [x] | P-836 | `return select<Int> { onReceive(ch) { return it } }`: a `select` as a value whose cases all return is refused (found by P-832) | P-832 | scout |
| [x] | P-837 | `f(sh is Sq)` as an argument of an inline function whose parameter is `Any?` is refused with a wrong message (found by P-826) | — | major |
| [x] | P-838 | A driver test looks up the newest `rt` on the network and fails in the hour after a release | — | scout |
| [ ] | P-839 | Measure: `sortedBy { }` that computes each key once instead of 27,096 times for 1000 elements (owner, 2026-12-29; 0.23.0) | — | major |
| [x] | P-840 | `m.forEach { (a, b) -> object : R { ... a ... } }` over a map: internal error `undefined: a` (found by P-830; 0.22.2) | P-830 | major |
| [x] | P-841 | The Go compiler crashes on the Go of a `takeWhile` whose condition holds a `last { true }` (found by P-830; 0.22.3) | P-830 | major |
| [x] | P-842 | `(x.takeIf { it != 10 } ?: 42) + 10` is an internal error, `cannot convert _t1 (*int) to type int` (found by the comparison with seed 2; 0.22.2) | P-830 | major |
| [x] | P-843 | `compareJvm -PreduceFindings` runs up to 40 rounds although nothing gets smaller (0.22.3) | — | scout |
| [x] | P-844 | Showcase: gokt-mqqt stops only after 10 s when a connection has not sent CONNECT; failures without a log line (found by P-792; 0.22.3) | P-792 | scout |
| [x] | P-845 | **Silently wrong**: an `object` in `m.forEach { e -> }` reads `e.value` as it was when the object was made, not after a write to the map (found by P-840; 0.22.2) | P-840 | major |
| [x] | P-846 | Golden `coroutines_papercuts` fails now and then under load: a job is cancelled before it has started (0.22.2) | — | major |
| [x] | P-847 | **Silently wrong**, rare: the entry of a map that is written during the walk is not live in the initializer of a top-level property, through `asSequence()`, and after a write through `val f = ::put` (found by P-845; 0.22.3) | P-845 | major |
| [x] | P-848 | **Silently wrong**, rare style: a `continue` or `break` in `finally` does not cancel a `return` of the `try` (found by the comparison with seed 3; 0.22.3) | — | major |
| [x] | P-849 | `xs.mapNotNull { null }.any { }` and other lambdas over a `List<Nothing>` are refused: `(Nothing) -> Boolean` has no Go type (seed 3; 0.22.3) | P-832 | major |
| [x] | P-851 | **Silently wrong**, rare: two `init` blocks that each declare a local of the same name, captured by an `object`: the second object gets the first value (found by P-847; 0.22.4) | — | major |
| [ ] | P-852 | Spike: GraalVM native image of compiler and backend, gokt without a JDK (found by the look at kotlin-compiler-go; future ticket, after the 0.22.x bug fixes) | — | major |
| [x] | P-854 | **Silently wrong**: a null `Any?` against a null `List?`, `Set?` or `Map?` is not equal, against an empty one it is (found by P-828; 0.22.4) | — | major |
| [x] | P-855 | A nullable `Pair` from an `if` in a top-level property is an internal error (found by P-828; 0.22.4) | — | major |
| [x] | P-856 | `compareTo` of a value of the type `Comparable<T>` is refused without a way out (found by P-828; 0.22.4) | — | major |
| [x] | P-853 | gokt-realworld: login is 13 % slower than the original Go program (found by the comparison with Kotlin Multiplatform; 0.22.4) | — | major |
| [x] | P-850 | The program calls itself gokt: help, messages, plugins, templates, header of generated files (ADR-0071; first after 0.22.2) | — | scout |
| [x] | P-857 | A `+` of two sequences with different element types is an internal error (found by P-849; 0.22.x) | — | major |
| [x] | P-858 | A `lateinit` local that an `object` captures is an internal error (found by P-851; 0.22.x) | — | major |
| [x] | P-859 | `lazy { object : R { .. } }` is an internal error; way out `lazy<R> { .. }` (found by P-851; 0.22.x) | — | major |
| [x] | P-860 | `sorted()` on a `List<Nothing>` is refused as ambiguous (found by P-849; 0.22.x) | — | major |
| [x] | P-861 | **Silently wrong**, rare: `==` of two `ChannelResult`s compares pointers (found by P-825; 0.22.4) | P-825 | major |
| [x] | P-862 | Internal error: `if` with two sequences of different element types; four misleading messages (found by P-835; 0.22.5) | — | major |
| [ ] | P-863 | `flatMapIndexedTo` and `String.flatMapIndexed` are missing (found by P-835; 0.23.0) | P-835 | scout |
| [x] | P-864 | **Silently wrong**, rare: a value class over a nullable list that holds null reads as null in a `T` (found by P-854; 0.22.5) | P-854 | major |
| [x] | P-865 | Internal errors: a nullable value class with several properties in a companion object and in an enum; `Level.MID::compareTo` (found by P-855; 0.22.5) | P-855 | major |
| [ ] | P-866 | `rt.Compare` finds an inherited `compareTo` by reflection: a typed Go method instead (found by P-856; 0.23.0) | P-856 | major |
| [x] | P-867 | **Silently wrong**, very rare: `==` of two failed `Result`s whose exception has an `equals` with an effect (found by P-861; 0.22.5) | P-861 | major |
| [x] | P-868 | `errors.Is(err, syscall.ECONNRESET)`: a Go value whose type implements `error` is refused where Go takes an `error` (found by P-844; 0.22.5) | — | major |
| [x] | P-869 | `remove` of a set and `distinct()` ask for the `hashCode` twice (the `maxBy` part: by design, P-631) (found by P-864 and P-860; 0.22.6) | — | major |
| [x] | P-870 | Three internal errors: `sortedBy` with a wider selector, `binarySearch(null)`, `ArrayDeque<Nothing>.plus` (found by P-860; 0.22.6) | — | major |
| [x] | P-871 | Refusals with a wrong reason or without a way out (found by P-864, P-865 and P-860; 0.22.6) | — | major |
| [x] | P-872 | Missing in the stdlib: `allDistinct`, `ConcurrentModificationException`, three annotations (found by P-860 and earlier batches; 0.22.6) | — | major |
| [x] | P-873 | **Silently wrong**, ordinary code: `sequence - list` removes nothing, `list + sequence` adds the sequence as one element (found by P-857; 0.22.5) | P-857 | major |
| [x] | P-874 | **Silently wrong** text of a `Lazy`; `isInitialized()` and a nullable `Lazy` are missing (found by P-857; 0.22.6) | P-857 | major |
| [x] | P-875 | A companion whose initialiser throws does so at program start; three internal errors (found by P-857; 0.22.6) | P-857 | major |
| [x] | P-876 | What P-869 left: `toSet()` of one element, `put`, `intersect`, `retainAll` call `hashCode` once more than the JVM (only an effect shows it) | P-869 | major |
| [x] | P-877 | `ArrayDeque.indices` is missing, internal error for an `Iterable<Nothing>` as an operand, `arrayOf("a").binarySearch(null)` is no exception (found by P-870) | P-870 | major |
| [x] | P-878 | `lazyOf(x)` is missing (found in the review of P-874) | P-874 | scout |
| [x] | P-879 | Top-level initialisers that Go rejects: a constant index out of range, a lambda or `lazy` that reads itself (found by P-874 and P-875) | P-875 | major |
| [x] | P-880 | **Silently wrong order**: the companion of a subclass starts before that of its superclass (found by P-875) | P-875 | major |
| [x] | P-882 | Internal errors: a top-level `by lazy` that reads itself through a function, `map += pairs` with a wider map (found by P-871; 0.22.x) | P-871 | major |
| [ ] | P-883 | `mapOf(p)` with a `Pair` value (found by P-871; 0.23.0) | P-871 | scout |
| [x] | P-884 | **Silently wrong order**: the arguments of a constructor call run before the companion of its class starts, and a value read before the call is read after it (found by P-880) | P-880 | major |
| [x] | P-885 | Internal error for an `Iterable` plus `null`; `contains` of an empty `List<Nothing>`, `groupByTo` with two lambdas and `Random` as a value are refused (found by P-876 and P-877) | P-877 | major |
| [x] | P-886 | **Silently wrong**: the companion of an enum class and of a value class does not start at the first use of the class (found by P-884) | P-884 | major |
| [x] | P-887 | **Silently wrong order**: the arguments of a companion function run before the class starts (found by P-886) | P-884, P-886 | major |
| [ ] | P-890 | A companion object (and `Dispatchers`) as a value of its own type, refused today with a way out (found by P-885; 0.23.0) | P-885 | major |
| [x] | P-891 | `linkedMapOf` as the destination of `groupByTo`, `associateTo`, `toMap` of an array or a `String` is refused (found by P-885) | P-885 | drone |
| [ ] | P-892 | **Silently wrong order**: an interface with a default method starts its companion with the first object of a class that implements it on the JVM, here at the first use of the companion (found by P-887) | P-880, P-887 | major |
| [ ] | P-893 | `@JvmStatic` in an `object`: the JVM evaluates the arguments before the object starts; decide, proposal won't fix (found by P-887) | P-887 | scout |
| [ ] | P-894 | **Silently wrong order**: a constructor call whose argument fails in a function of the program has not started its class (found by P-887) | P-887 | scout |
| [ ] | P-895 | **Silently wrong**: a companion as a value of its interface ignores its own `toString` and `equals`, and fails in a hash set or map (found by P-887) | P-887 | scout |
| [x] | P-530 | `Comparator<in T>` parameters, `compareBy(comparator) { }`, `maxOf(a, b, comparator)`; a smart cast of `T?` given to `Comparator<T>.compare` is Go that does not compile (found by P-502) | P-502 | scout |
| [x] | P-531 | Small gaps found by the text tickets: `'a'.equals(x)`, `"a".equals(any)`, `println('a'..'e')`, `CharSequence?`, an unnecessary temporary | P-497 | scout |
| [x] | P-452 | **Silently wrong.** Writes to a Go field of type `map[K]Struct` (`s.m[k] = v`, `remove`, `clear`, `s.m[k]?.x = 1`) go to a copy of the map (found in the review of P-443) | P-443 | major |
| [x] | P-445 | **Silently wrong.** A member `fun string()` becomes Go `String()`, so `println(x)` / `"$x"` call it (MQ-002) | — | major |
| [x] | P-441 | Binder: stubs that do not compile (nats.go `Result` twins need `noinline`, **blocker**; `math/rand/v2` generic `N`) + `Result` twins of interface methods (NG-012, NG-008, MQ-011) | — | major |
| [x] | P-447 | Go that fails the type check: safe-call `toString()` of a Go interface, `group { g -> }` shadowing, `===` of a type parameter, nullable `object` types (NG-009, NG-015, NG-001, MQ-006) | — | major |
| [x] | P-443 | `add` to a Go slice field of funcs or struct values (lambda adapter, dereference) (MQ-016, MQ-017) | P-442 | major |
| [x] | P-442 | Pointers to unsigned / named numbers (`*uint32` fields, `*time.Duration` results), named slice results (MQ-014, MQ-010, MQ-015) | — | scout |
| [x] | P-444 | Data classes with Go named-type (`Duration`) or array (`ByteArray`) properties (NG-003, MQ-001) | — | scout |
| [x] | P-448 | Inline-function gaps: nullable `val` default, `Unit?` expression body, smart cast of a nullable parameter, reified `simpleName` in a member (NG-010, MQ-013, MQ-018, MQ-007) | P-447 | major |
| [x] | P-449 | Stdlib gaps: `days`, `orEmpty`, `AtomicLong(initial)`, `CharSequence.none`, `MutableList.removeAll { }`, `Iterable.toSet()`, `assertIs` (NG-002, NG-005, NG-013, NG-014, MQ-003..MQ-005) | — | drone |
| [x] | P-446 | Builder DSL naming collisions (`fun options` / `class Options`) and property `@GoTag.Json` dropping the class naming (NG-004, NG-007) | — | scout |
| [x] | P-450 | Readable Go: early `return` in an inline helper as `for { break }`, needless temporaries before a hoisted argument (MQ-012, MQ-019) | — | major |
| [x] | P-451 | Tooling: `gen/` kept on a failed build, external test packages for fixtures, `go.` import hint, `bind.nonNull` additions, docs for struct results (MQ-020, MQ-008, NG-011, NG-006, NG-016) | — | scout |
| [x] | P-453 | External test packages (`package a_test`), so that fixtures may import the package under test (MQ-008, split from P-451) | — | scout |
| [x] | P-454 | A second `compareTo` in a `Comparable` class renames the Go method: `sorted()` throws `ClassCastException` (noticed in P-445, confirmed) | P-445 | major |

## DOC · Documentation site
| ✓ | ID | Title | Depends on | Route |
|---|---|---|---|---|
| [x] | DOC-01 | Docs site scaffold: Astro + Starlight + Neo Grotesque (coast), static build into `documentation-static/`, gh-pages publish script, README link | — | drone |
| [x] | DOC-02 | Docs content: getting started, language guide with verified examples (trailing lambdas, scope functions, ...), Go interop, agent reference | DOC-01 | scout |
| [x] | DOC-03 | Docs content: design decisions, the "why" behind the dialect from open questions, ADRs and D1-D22 | DOC-01 | scout |
| [x] | DOC-04 | Docs: gokt library dependencies guide page, multi-program setups (several `fun main`, GK-002) + `reference/agents.md` refresh for P-146..P-168 | P-158..P-170 | scout |
| [x] | DOC-05 | Docs examples: small, varied snippets shown as `gokotlin.kt \| result.go` tabs, generated and checked from example sources (owner request; pilot done, rest after P-242..P-247) | DOC-02, P-241, P-242..P-247 | major |
