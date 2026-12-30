# ADR-0071: The application is called gokt; how texts mention Kotlin

- Status: Accepted (owner, 2026-12-30)
- Ticket: P-850

## Context

"Kotlin" is a trademark. The [guidelines of the Kotlin Foundation](https://kotlinfoundation.org/guidelines/) (read 2026-12-30) allow it to refer to the language ("for Kotlin®", "compatible with Kotlin®"), and say "Do not incorporate Kotlin into the product name". They ask for the ® at the first or most prominent mention, rule out the possessive form and alternative spellings, and do not want the word used "to refer to any other programming language". Repository and package names, forks and dialects are not mentioned there.

## Decision

1. The application is called **gokt**, as its command. Texts for users and all Markdown files say gokt.
2. The repository, the Go modules, the Gradle and Maven coordinates, the packages `gokotlin.*` and the address of the docs site keep their names, so no project has to change its code.
3. gokt is described as "a compiler and Gradle plugin that turns Kotlin® source code into readable Go and native binaries", not as a dialect. `docs/dialect.md` and the page `/reference/dialect-rules/` keep their addresses.
4. The sign ® stands once, at the most prominent mention, as the guidelines ask: in the first sentence of the README, of the showcase README and of the docs home page. Everywhere else it is plain "Kotlin" (the first version of this ADR had it in all prose, changed by the owner the same day).
5. README and docs say that gokt is an independent open source project without funding or commercial interest that is meant to be used, and not affiliated with the Kotlin Foundation or JetBrains.
6. The owner plans to ask the Kotlin Foundation before the beta, also about the names of point 2.

## Consequences

- What the program itself prints and writes still says "gokotlin" in places: P-850.
- If the Foundation objects to the names of point 2, renaming them breaks every project (imports, `go.mod`, plugin ids). That is cheaper before the beta than after it.
