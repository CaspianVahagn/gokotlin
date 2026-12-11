# P-217 · A top-level `var` of an `Iterable` type is declared at the type of its first value (found in P-215)

| Field | Value |
|---|---|
| Stage / WP | compiler (collections, ADR-0021 follow-up), found in P-215 (Q564) |
| Depends on | — |
| Route | major |
| Spec | ADR-0021 (Q124), `IrToGo.backingVariable`, P-211 (the same for a local `var`) |

## Goal
A top-level `var x: Iterable<T> = listOf(...)` is a Go `var X rt.Iterable[T] = ...`, so a later `x = other` of another `Iterable` compiles.

## Scope
- in: `var kept: Iterable<Int> = listOf(); fun keep(xs: Iterable<Int>) { kept = xs }` is `var Kept = rt.SliceIterable[int]([]int{})` today and `Kept = xs` a vet error
  (`cannot use xs (variable of interface type rt.Iterable[int]) as rt.SliceIterable[int] value in assignment`, seen 2026-12-11 in P-215). `backingVariable` drops the
  declared type when the initializer is typed (`GoTyping.isTyped`), as the local `var` did before P-211. Check the same for a `var` property of a class (field type) and any
  other interface-typed top-level `var` whose initializer has a narrower Go type.
- out: P-215 (a `MutableList` as an `Iterable`, whose `rt.PtrIterable` already returns `rt.Iterable[T]`)

## Deliverables
- `compiler/backend`; golden case (output)

## Acceptance criteria
- [x] the form above compiles and prints Kotlin's result; a top-level `val` keeps its short declaration where the Go types agree
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
P-211's `upcast` condition in the local-variable codegen (`v.isVar && TypeMapper.isIterable(v.type) && ...`) is the pattern.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `IrToGo.backingVariable` declares a top-level property at its own Go type by the rule of a local: the `upcast` / `toAny` conditions of `variable()` are
  now the shared `needsDeclaredType(declared, isVar, initType)` (same semantics for a local): a `var` of an `Iterable` / `Iterator` type whose initializer has another Go
  type (`var Kept rt.Iterable[int] = rt.SliceIterable[int]([]int{})`, `var KeptIt rt.Iterator[int] = NewCountIt(7)`), a `val` / `var` of an interface of the program, an
  open class or a Go interface whose initializer is another class (`var Current Shape = NewCircle(1)`, `var SomeBase Base = NewDerived()`, `var Reader io.Reader =
  strings.NewReader("abc")`), an `Any` holding a class (`var Any any = NewCircle(1)`). For a top-level property also an `Any` / `Any?` / `Comparable<*>` (Go's `any`)
  whose initializer has another Go type (`val anyInt: Any = count` is `var AnyInt any = Count`, else `anyN = "s"` and the type assertion of a smart cast were vet
  errors). A `val` of an `Iterable` type and every property whose Go types agree keep `var X = init` (`var Fixed = rt.SliceIterable[int](...)`, `var Count = 0`).
  Checked, not broken: fields of a class and of an `object` are declared at their type in the struct (`Xs rt.Iterable[int]`, `S Shape`); a nullable interface from a
  nullable class reference was already typed (`var FromNullable Shape = rt.IfaceOrNil[Shape](MaybeCircle)`); `Comparable<*>` of a constant was already `var Cmp any = 1`;
  an initializer that needs statements (`func() T {...}()`) has the property's type. Golden `top_level_iface_var` (output checked by hand against Kotlin).
- Deviations from ticket/spec (+ ADR link): none; the `any` case goes beyond the local rule (the same bug of a local is Q576, not fixed here: the ticket is top-level).
  The ticket file was moved with `mv`, not `git mv` (the brief keeps this work unstaged, apart from the staged P-225).
- Findings / open questions added to docs/open-questions.md: Q576 (a local `Any` / `Comparable<*>` of a typed value of another Go type: vet error). Q564 closed.
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=top_level_iface_var` PASS (gofmt, vet, stdout); every golden with a top-level property (40 cases,
  e.g. `toplevel_props`, `mutable_list_iterable_view`, `inline_noinline`, `embed_files`, `embed_errors`, `delegation_top`, `lateinit_top_local`, `vararg_any_box`,
  `reified_casts`) and the P-211 / local neighbours (`template_var_switch_edges`, `user_iterable_widening`, `user_iterable_interfaces`, `stdlib_iterable_widening`,
  `casts_any_local`, `interfaces`, `iterators`, `go_iface_result`, `type_param_into_iface`) one by one: all PASS, no existing `.go` changed;
  `./gradlew :compiler:backend:test` PASS. Launcher: its only typed top-level property is the `@GoEmbed val initFiles: FS` (not this path), `launcherSync` not run.
  Docs: `docs/dialect.md`, `../gokotlinDocs` `guide/basics.mdx`, `guide/generics.mdx`, `reference/agents.mdx` edited; `pnpm run publish` not run (brief).
