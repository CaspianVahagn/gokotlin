# P-805 · Messages that recommend an `-X` flag which gokt does not have

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | drone |
| Spec | — |

## Goal
A message of the Kotlin frontend about a feature that is switched off says what a user of gokt can do.

## Scope
- in: collection literals, companion blocks and explicit context arguments name an `-X...` flag, but gokt has no way to pass one
- in: find all such messages of the frontend that can reach a user, not only these three

## Deliverables
- the message in `compiler/frontend-bridge`, diagnostic golden

## Acceptance criteria
- [x] No message of a gokt build names a flag that gokt does not accept
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the Kotlin 2.5 spike of P-514 (2026-12-28).

## Completion note

- Date: 2026-12-31
- Cause: Kotlin renders `UNSUPPORTED_FEATURE` with the compiler argument that turns the feature on, or the language version that has it, and a few messages have an argument in their text. gokt has neither.
- Change: `MissingFeatures` in `frontend-bridge`, called where all messages of the frontend are rendered (`Pipeline.collect`). It decides on the diagnostic factory and the `LanguageFeature`. Collection literals, `operator fun of`, companion blocks, companion extensions, a context argument by name, `val (a = x) = p`, a type alias inside a function and error classes have a text with the way out; each other feature is "not available in gokt", so none can name an argument.
- The warning about the `copy()` of a data class whose constructor is not public recommended a flag and two annotations that the stdlib does not have. It names what works: a public constructor, no data class, or `@Suppress` with the name of the warning.
- "Array literals outside of annotations are unsupported" is no longer shown: Kotlin always reports it together with the collection literal at the same place.
- Opt-in: Kotlin's messages name no argument, and what they recommend (`@X`, `@OptIn(X::class)`) works; unchanged, now with a test.
- Kotlin's message tables have seven messages that name an argument. Two can be reported here and have a text of ours (the reference to a declaration with context parameters since P-810, `copy()`); five cannot, with the reason in `MissingFeaturesTest`. The test fails when an upgrade of Kotlin adds one.
- Goldens `missing_features_unsupported`, `missing_features_ways` (the ways out, compared with JVM Kotlin), `data_class_copy_warning`.
- Deviations: none. ADR-0001 lists the internal APIs.
- Known limit: `companion fun A.f()` gets Kotlin's "Modifier 'companion' is not applicable inside 'file'" and an unresolved reference first; the platform checker that reports the feature runs only without such errors.
- Verification: `:compiler:frontend-bridge:test` 104 and `:compiler:driver:test` 361 (2 skipped), 0 failed; the golden runner over 218 cases (every one with an `.err` or `.warn` file, and `suppress_on_expression`): 218 passed; with `--prod` 213 passed, 0 failed, 5 skipped; the two programs that compile are the same as on the JVM, normal and `--prod`. Not run: the full suites, `e2eTest`, `launcherCheck`. The docs site is not changed here.
