# P-753 · Docs site: the rest for 0.21.0-alpha

| Field | Value |
|---|---|
| Stage / WP | DOC, 0.21.0-alpha |
| Depends on | P-729, P-733, P-735, P-737, P-743, P-746 to P-749 |
| Route | scout |
| Spec | ../gokotlinDocs, `reference/agents.mdx` first |

## Goal
The site and the agent reference page describe 0.21.0-alpha, and every rule of the agent reference page has been tried once.

## Evidence
Three rounds on 2026-12-26 / 27. Round 3 tested the tool commands, dependencies, DSLs, fixtures and most interop rows of `reference/agents.mdx` with real projects and corrected seven items; it found P-746 to P-749.

## Scope
- in, text to add: P-719, P-730, P-731 (identity of `StringBuilder` / `Regex`, `Result` with a null list, `equals` / `hashCode` of exceptions) and what the tickets above report
- in, text to update: `reference/not-supported.md` quotes the old message of `is List<*>` (P-743)
- in, not tested yet: `gokt setup` downloads; `module:` dependencies; offline behaviour with `go.sum`; the Gradle tasks (`goktSync`, `goktRun`, `goktTest`, workspace sync); a refused `gokt add`; the switches in a real terminal; `GOKT_JVM_OPTS`, `GOKT_AOT`; rows that need third-party modules (jwt `Keyfunc` / `MapClaims`, moby `Opt`); the `[]error` conversion
- in: `scripts/examples.mjs --check` over all examples at the end
- owner decides: older pages still carry ticket numbers (`P-…`), the agent reference page has none
- out: building and publishing the site (owner)

## Acceptance criteria
- [x] Each item above is done, or named as not tested with the reason
- [x] No ticket numbers in new text

## Progress
2026-12-27, round 4: the texts of P-719, P-729 to P-731, P-733, P-735, P-737, P-742, P-743, P-746 to P-751 are on the site; `examples.mjs --check`: 223 of 223. Tested with real projects: a refused `gokt add`, offline with `go.sum`, `module:` through a file proxy, `GOKT_JVM_OPTS` / `GOKT_AOT`, the Gradle tasks in a project and a workspace, the switches on a pseudo terminal, `[]error`, jwt, moby `Opt`. It found P-761.
Left: the texts of P-741, P-755, P-744, P-761. Not tested, with reason: `gokt setup` and downloads (would change this machine), interactive prompts, IntelliJ (owner), the site build (owner).

## Completion note
2026-12-27: the last texts (P-741, P-744, P-755, P-756, P-757, P-761, P-764) are on the site, `reference/agents.mdx` read as a whole against the CHANGELOG; two incomplete statements in `not-supported.md` and one in `dialect.md` corrected. `examples.mjs --check` against `af538668`: 223 of 223. Not tested: the site build and the publishing (owner), `gokt setup` with downloads, interactive prompts, IntelliJ (owner). If P-766 changes a quoted message, the quote is updated with it.
