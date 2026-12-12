# DOC-05 · Docs examples: small, varied, real-world snippets shown as `gokotlin.kt | result.go` tabs

| Field | Value |
|---|---|
| Stage / WP | Documentation site (owner request 2026-12-12) |
| Depends on | DOC-02, DOC-03, P-241 |
| Route | major |
| Spec | `docs/github-pages.md`, `../gokotlinDocs` (Astro 7 + Starlight 0.43), CLAUDE.md DoD 5 |

## Goal
Owner: "In almost all cases where code is presented, it's golden case code of prints. That is not particularly useful. All examples should be more straightforward, and actually show some variation. Also it should show the produced Go code. For that you may use Starlight tabs: gokotlin.kt | result.go."

Every Kotlin example on the guide, interop, landing and (where they show Kotlin behaviour) decisions pages becomes a short, purposeful snippet (a realistic function or type, not a `println` dump of edge cases), shown with the Go that gokotlin really generates.

## Scope
- in:
  - **Example sources** in `../gokotlinDocs/examples/<section>/<page>/<name>.kt` (one compilable file each, own `package`), with the generated Go stored next to it as `<name>.go`.
  - **Generator** `../gokotlinDocs/scripts/examples.mjs` (or `.sh`), run via `pnpm run examples` (regenerate) and `pnpm run examples:check` (fail when a stored `.go` differs from a fresh compile). It compiles each `.kt` with the gokotlin CLI of the sibling checkout (`../gokotlin/cli/build/install/gokt/bin/gokt-jvm`, `JAVA_HOME` from `mise where java` in `../gokotlin`) in a scratch Go module whose `rt` is `replace`d to `../gokotlin/rt`. It skips unchanged inputs (content hash), cleans the Go for reading (drops the `// Code generated` header and every `//line` directive, keeps `package` and imports, then gofmt), and fails on any gokt or `go vet` error.
  - **Component** `src/components/Example.astro`: `<Example src="guide/basics/greeting" />` renders the theme's `Tabs` from `@neo-grotesque/ui` (Svelte 5, owner decision 2026-12-12; API in the theme docs: `items` `{ id, label, icon?, badge? }`, bindable `active`, `variant` line/block/pill, `panel` snippet) with the tabs `gokotlin.kt` and `result.go`, the code itself through Starlight's `<Code>` (Expressive Code); the selected tab is synced page-wide. The sources are read with `import.meta.glob('../../examples/**/*.{kt,go}', { query: '?raw', import: 'default', eager: true })`. An optional `focus` prop (a Go function or type name) shows only that declaration plus imports, for long outputs. An optional `output` prop or `<name>.out` file adds a short third block *below* the tabs, only when the output is the point.
  - **Rewrite** of the code examples on every page under `guide/`, `interop/` and `index.mdx`, plus the decision pages whose Kotlin snippets show language behaviour. `.md` pages that get an `<Example>` become `.mdx` (keep their URLs).
- out:
  - shell / CLI / `gokt.yaml` / file-tree / Gradle snippets (`start/`, `reference/commands`)
  - diagnostics shown as text
  - Go-only snippets that are not generated output (e.g. a Go caller of exported code)

## Example style (the contract for every rewritten example)
- 5 to 25 lines of Kotlin, one idea per example, named after what it does (`parsePort`, `Invoice.total`, `retry`), with realistic domain names, not `foo`/`x`/`a`.
- Several examples per page that *vary* the construct (e.g. null safety: safe call chain, elvis with early return, smart cast, `let` on a nullable, nullable collection), instead of one example that prints twenty cases.
- `println` only where output is the purpose (a `main` that demonstrates a run), never as the way to enumerate cases. Edge cases (overflow, NaN, `Int` is 64-bit) stay in prose, tables or one focused example.
- Prose keeps the Go mapping explanation; the result.go tab shows it, so text like "becomes `rt.Ptr(...)`" should point at the tab, not repeat it.
- Every example compiles with the current compiler (`pnpm run examples:check` green) and `go vet` is clean.

## Acceptance criteria
- [ ] `pnpm run examples` and `pnpm run examples:check` exist and work from a clean checkout (with `../gokotlin` built: `:cli:installDist`); documented in the docs repo README and `docs/github-pages.md`.
- [ ] `<Example>` renders the two neo-grotesque tabs with tab sync across the page; the `focus` option works.
- [ ] No page under `guide/` or `interop/` (and `index.mdx`) keeps a `println`-dump example; every Kotlin code block there is an `<Example>` or a deliberate exception (non-compilable fragment such as a single signature), listed in the completion note.
- [ ] `(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)` succeeds; `documentation-static/` updated.
- [ ] `reference/agents.mdx` keeps its compact form (agents read it as text); no tabs needed there.

## Notes
Pilot first: tooling + `guide/basics` + `guide/null-safety`, reviewed by the sentinel, then the remaining pages in two parallel batches.

## Pilot note
- Date: 2026-12-12
- Scope of the pilot: tooling + `guide/basics.mdx` + `guide/null-safety.mdx`. The ticket stays open for the remaining pages (two batches).
- Generator `../gokotlinDocs/scripts/examples.mjs`, `pnpm run examples` / `pnpm run examples:check`. One scratch Go module per parallel job (`node_modules/.cache/gokt-examples/work-<n>`, go.mod `replace`s `rt` with `../gokotlin/rt`, `GOWORK=off`); per example: copy the `.kt` to `src/main/kotlin`, `gokt-jvm build --no-cache`, `go vet ./gen/...`, strip the header and `//line` directives, gofmt; several Go files are joined after a `// gen/<path>` line. A library example lands in `gen/<kotlin package path>/`, a `fun main` example in `gen/cmd/<last package segment>/` (one `fun main` per build, so examples are not batched). Opt-in `<name>.out`: the program is run (`go run`, 120 s limit) and its stdout stored, so output shown on a page is checked too. Cache key = sha256 of the `.kt` + compiler jars + `go version` + the script; `--check` always compiles afresh; `.go` files without a `.kt` fail both modes. Filters (`pnpm run examples guide/basics`), `--force`, `--jobs n` / `EXAMPLES_JOBS` (default 2).
- Timing (15 examples, 2 jobs): cold 53-57 s, warm (nothing changed) 0.5 s, `examples:check` 55 s; 4 jobs: 41 s. Each compile is ~6-7 s, almost all JVM + compiler start-up.
- Component `src/components/Example.astro` + `ExampleTabs.svelte`. **Deviation (owner, 2026-12-12):** the tabs are the theme's `Tabs` from `@neo-grotesque/ui` (variant `line`), not Starlight's `<Tabs syncKey>`; both code blocks are Starlight `<Code>` rendered in Astro and passed in as the Svelte slots `kt` / `go`. Page-wide sync by a window event `gokt-example-tab`, persisted in `localStorage['gokt-example-tab']`; the clicked tab keeps its screen position while the examples above it change height. Without JavaScript the Kotlin panel is shown. `focus` (a Go name, `Type.Method`, or an array) shows those declarations + `package` + imports, an unknown name fails the build with the list of declared names. Output block from the `output` prop or `<name>.out`. In `llms*.txt` (Astro container without the Svelte renderer) the example is two plain code blocks titled `gokotlin.kt` / `result.go` (`result.go (excerpt)` with `focus`).
- Pages: no Kotlin fence is left on either page (no exceptions). Basics: greeting, invoiceTotal, population (+ output), humanSize, rot13, packRgb, requestStats, parseNames; the number edge cases of the old println dump are an "Expression | Result" table (re-verified with the current compiler). Null safety: customerCity, shippingLabel, normalizeEmail, displayName, parsePort, requireToken (+ output), nullableSmartCast (`focus="Describe"`, + output); the `<details>` with the Go of `city` is replaced by the result.go tabs.
- Docs: `../gokotlinDocs/README.md` (new), `docs/github-pages.md` section "Code examples".
- Verification: `pnpm run examples:check` green (15 checked); `NODE_USE_SYSTEM_CA=1 pnpm run build` green; headless Chromium on the built site: light/dark/no-JS screenshots, tab sync on all 8 examples, preference carried to the next page, keyboard arrows, copy button inside the Go panel, no console errors. `pnpm run publish` not run (pilot).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations:
- Findings / open questions added: Q…
- Verification:
