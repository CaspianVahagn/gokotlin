# P-21 · Class model gaps, phase 2: what P-09 still reports

| Field | Value |
|---|---|
| Stage / WP | post-POC; from P-09 |
| Depends on | P-09 |
| Route | scout |
| Spec | docs/open-questions.md Q191 Q192 Q193 Q194; docs/adr/0017-class-model-gaps.md |

## Goal
The constructs that P-09 reports with a diagnostic (and two of its runtime shortcuts) compile to correct Go.

## Scope
- in: Q193 top-level and local `lateinit`; a `fun interface` with a default member or a superinterface as a SAM target; an enum entry body with its own property or `init` block; a companion implementing a supertype
- in: Q192 a companion `init { }` block, `ExceptionInInitializerError` for a panicking lazy initialiser, objects on `rt.ClassInit` (no deadlock on a self-reading initialiser, which is reported today, Q93)
- in: Q194 `ClassName@hash` with the Kotlin class name (open class, object, nested class)
- in: Q191 enum `init` code at the first use of the enum, if a program needs the order
- out: generics representation (P-17)

## Owner decisions (2026-12-03)
- Q191: enum `init` code **stays at program start** (Go `func init()`); enum entries remain Go `const`s. Document the difference from Kotlin (first use), no lazy enums.
- Q192 default accepted: a companion whose initialiser panics gives `ExceptionInInitializerError` on the first use and `NoClassDefFoundError` on later uses, as on the JVM (no re-run).

## Acceptance criteria
- [x] one golden case per construct; the matching `*_unsupported` rejections removed or replaced by what stays unsupported
- [x] Q191 Q192 Q193 Q194 dispositioned; `docs/dialect.md` updated; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-03
- Summary: Q193: top-level and local `lateinit` is `rt.Lateinit[T]` (`rt/lateinit.go`; `IrToGo` read / write / `isInitialized`); a `fun interface` with default members and superinterfaces of the program is a SAM target (`ClassCodegen.samMethod` / `samFuncDecls`: forwarders for the defaults; a generic abstract method is a Kotlin error); enum entry bodies may have own properties, `init` blocks and an overridden `var` (package variables of the entry, set in the Go `init()`, `entryBodyInit`, `isEntryVariable`; a nested class is a Kotlin error); a companion may implement interfaces of the program (`companionValue`: struct `pCompanionType`, var `PCompanion`). Q192: companion `init { }` blocks (`ClassLowering.initBlocksToFunctions`, origin `INIT_BLOCK`, statements in `initXCompanion`), `rt.ClassInit` with `ExceptionInInitializerError` then `NoClassDefFoundError` (new `LinkageError` family in `rt`, stdlib and `TypeMapper.EXCEPTIONS`), objects on `rt.ClassInit` with the instance stored before the initialisers (Q93: no deadlock, half-initialised read), fast path one atomic load. Q194: `rt.RegisterClassName` registry, generated `func init()` for a class without `toString` whose struct has another name. Q191: documentation only (owner decision), `docs/dialect.md` Enums.
- Deviations from ticket/spec (+ ADR link): ADR-0017 amendment (P-21). A companion may implement interfaces of the program only (`Comparator` has no stdlib type; Q216). `ClassName@hash` prints the Kotlin simple name, not the JVM's `Box$Item` (Q216). A `val` that an entry overrides still evaluates its initialiser at each read (P-09, Q216).
- Findings / open questions added to docs/open-questions.md: Q216; Q191 Q192 Q193 Q194 and Q93 dispositioned.
- Golden changes: `.go` of 20 existing cases changed: `casts_any_local classes_naming companion_lazy_init data_object_sealed default_tostring delegation extensions_members inheritance inheritance_members iterable_values lateinit_check nested_class nested_collision nested_marker_clash nested_sealed object_extends_class objects objects_anonymous_capture sealed sealed_open`. Why: (1) all but `companion_lazy_init` get the generated `func init() { rt.RegisterClassName(new(AnimalBase), "Animal") }` of Q194 (an open class, an object or a nested class without `toString`); (2) `companion_lazy_init` (`var configClassInit = rt.ClassInit{Name: "Config"}`, the `Name` is new) and the lazy objects of `data_object_sealed`, `delegation`, `object_extends_class`, `objects` (`xClassInit.Run(func() { newX() })` and the instance stored by the constructor instead of `sync.Once`, so no `sync` import). Removed: `lateinit_unsupported` (supported), `object_self_init.err` (the case is now a run case with `.out`). Rewritten: `interfaces_unsupported` (a generic default member stays unsupported), `objects_unsupported` (a companion that extends a class, a companion extension, a nested class in a companion), `enums_unsupported` (a delegated / lateinit property in an entry body). No existing `.out` changed.
- New golden cases: `lateinit_top_local`, `fun_interface_sam_full`, `enum_entry_state`, `companion_supertype`, `companion_init_errors`, `object_self_init` (now run), `class_names`.
- Verification: `mise exec -- ./gradlew check :cli:test e2eTest` (pass, 220 golden cases, 5 e2e apps); `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` (pass).
