# P-67 · `!!` on a value that is already non-null (smart cast) is an error

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; found by P-51, the native launcher) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; docs/adr/0033-native-gokt-launcher.md (Consequences: gaps found while writing the front end become tickets) |

## Goal
`x!!` where the compiler knows `x` is not null is a warning (as in Kotlin) and compiles.

## Scope
- in: `assertTrue(e.message!!.contains("x"), e.message!!)` (the second `!!` follows a smart cast), `!!` on a `String` that came from an elvis or a null check
- out: other unsupported `!!` receivers

## Deliverables
- `compiler/backend`, golden case `not_null_assert_redundant`

## Acceptance criteria
- [ ] the case compiles with the warning `Unnecessary non-null assertion` and no `error: unsupported: !! on kotlin.String`
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51 (`launcher/src/test/kotlin`): the frontend warns `Unnecessary non-null assertion (!!) on a non-null receiver of type 'String'` and the backend then fails with `error: unsupported: !! on kotlin.String`. The tests use `val msg = e.message ?: ""`.
