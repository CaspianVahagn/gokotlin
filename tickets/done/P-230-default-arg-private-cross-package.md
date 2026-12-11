# P-230 · A default argument that names a private declaration of another package is Go that does not compile (found in the P-198 spike)

| Field | Value |
|---|---|
| Stage / WP | found in the P-198 spike (docs/research/2026-12-p198-header-spike.md, "Noticed") |
| Depends on | — |
| Route | major |
| Spec | `DefaultArgsLowering` (defaults copied to the call site, no `$default` function), plan §3.2 naming, ADR-0045 (libraries under A) |

## Goal
`package lib; private val defaultGreeting = "hello"; private fun suffix() = "!"; fun greet(name: String, greeting: String = defaultGreeting + suffix())`, called as `greet("world")` from `package app`, builds and prints `hello!`-based output, as in Kotlin.

## Scope
- in: today `gokt build` succeeds and `go build ./gen/...` fails with `undefined: lib.defaultGreeting` / `undefined: lib.suffix`: the default expression is copied to the call site in another Go package and reads unexported names. Choose a fix (e.g. when a default names a declaration not visible at the call site, generate an exported default helper in the callee's package, `GreetDefaultGreeting()`, and call it; or export such declarations under a mangled name) and record it in docs/dialect.md. Also a library under ADR-0045 A, `internal` declarations, and a default that names a private member of the callee's class.
- out: header linking (P-198).

## Acceptance criteria
- [x] the form above (multi-package golden) compiles and prints Kotlin's result; a same-package call keeps today's inlined default (no `.go` change for existing goldens unless justified)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Kotlin evaluates the default in the callee's scope; evaluation order of arguments and defaults stays Kotlin's (P-41 era rules in docs/dialect.md).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: at a call from another Kotlin package (another Go package, a library of `dependencies:` included), an omitted default that names a declaration Go does
  not export (`private` / `protected`, local or lifted anonymous classes, also in a type, also through a same-package default it leaves out) is no longer copied:
  the call passes an exported helper of the callee's package, `lib.Greet("world", lib.GreetDefaultGreeting())`, with
  `func GreetDefaultGreeting() string { return defaultGreeting + suffix() }` placed after `Greet`. New `compiler/backend/.../lower/DefaultArgHelpers.kt` (detection
  `hidden`, one cached helper per parameter, made on the first call that needs it and lowered by `DefaultArgsLowering` at once, placed after the top-level declaration of the
  function when every file is lowered); `DefaultArgsLowering` puts the helper call where the copy went, so substitution of the parameters it reads, temporaries and the
  evaluation order are the copy's. Helper parameters: the parameters the default reads (earlier parameters, dispatch / extension receiver; an `object` / companion
  receiver is read, not passed); type parameters of the class and the function when the default needs them, the call's type arguments (the class's from the receiver
  type, also through a supertype or a type-parameter bound; from the constructor / delegating call). Names `<fun>Default<Param>`, `<Receiver>_<fun>Default<Param>`,
  `<Class>_<fun>Default<Param>`, `New<Class>Default<Param>`; `GoNaming`: a helper is no overload, yields on a clash (rank 3, no rename warning) and is listed `// internal`
  for `gokt api-dump`. A receiver whose class type argument is unknown (`Box<*>`) is a diagnostic (the same call is unsupported in one package too). New origin
  `GoktOrigins.DEFAULT_ARGUMENT`. Same-package calls and defaults that name only public / `internal` declarations keep the copied expression (no existing golden changed).
  Goldens: `default_arg_private_cross_package` (packages `app`, `lib` in two files, `util`: private top-level val / fun, an earlier parameter, a nested same-package default,
  evaluation order with a named argument after the default, `internal`, extension, lambda, private member through the receiver, constructor, object, companion,
  delegating constructor of a subclass in `app`, `protected` member called through the base type, generic member / function / result-only type parameter (`[int]`),
  generic constructor and delegating call, data class `copy` of a private property, `if` default, anonymous object, a default calling a third package's function with its own
  hidden default, a call inside a lib `inline` function inlined into `app`, a callable reference adapter, a user function with the helper's name, a same-package call in
  another file; `App.kt` sorts before `Lib.kt`, and the output was checked byte-identical with the program file renamed to sort after it); negative
  `default_arg_private_cross_package_unsupported` (`.err`). `tests/e2e/library_dependency`: a library default naming a private and an `internal` declaration
  (`dsl.Label("kotlin", dsl.LabelDefaultPrefix())`). Unit test `ExportNamingTest` (the helper in `internalExports` / `apiMarks`). `docs/dialect.md` (defaults section).
- Deviations from ticket/spec (+ ADR link): none (the ticket left the approach open; the helper is recorded in docs/dialect.md).
- Findings / open questions added to docs/open-questions.md: Q581 (a call through a fake override that omits a default is unsupported, also in one package),
  Q582 (a lambda default whose body inlines a stdlib function with a `return`), Q583 (an omitted `vararg` with a default), Q584 (helpers are made per
  compiled selection: with `@GoBuild` a call only a later selection makes is missing from the Go of an unconstrained file written before).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=default_arg_private_cross_package` PASS (`.go` written with `-PupdateGolden`, then PASS without it;
  `gofmt -l` empty, vet stage clean, `//line` on the helpers points at the default expression); `-Pcase=default_arg_private_cross_package_unsupported` PASS; one by one, all
  PASS with no `.go` change: `args`, `args_order`, `classes_ctor`, `collection_fusion_inline`, `defaults_regression`, `docs_interop_examples`, `enums`, `export_defaults`,
  `export_defaults_clash`, `export_defaults_constructors`, `export_defaults_unsupported`, `export_errors`, `function_type_widening`, `go_bytes_bytearray`,
  `go_struct_embedding`, `go_struct_embedding_errors`, `int64_semantics`, `nullable_collections`, `suspend_basic`, `unsigned_more` (every golden with a parameter default),
  `export_inherit`, `go_iface_packages` (the multi-package cases), `data_class`, `data_class_collections`, `data_object_sealed`; `./gradlew e2eTest -Pcase=library_dependency`
  PASS; `./gradlew :compiler:backend:test` PASS; `:compiler:driver:test --tests ExportNamingTest --tests GoCallsTest --tests CollectionChainFusionInlineTest` PASS.
  Docs site (`../gokotlinDocs`, shared) not edited here: the edits for `guide/functions-and-lambdas.mdx` and `start/libraries.mdx` are in the report; `pnpm run publish`
  left to the sentinel. Full gate by the sentinel.
