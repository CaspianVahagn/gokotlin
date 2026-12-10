# DOC-04 · Docs: gokotlin library dependencies guide, multi-program setups, agents reference refresh for the genki wave

| Field | Value |
|---|---|
| Stage / WP | docs site, owner request 2026-12-10 |
| Depends on | P-158 .. P-170 (run last, so the reference describes the final behaviour) |
| Route | scout (verifies several build layouts end to end) |
| Spec | `docs/dialect.md` "Dependencies on other gokotlin projects (P-145, ADR-0045)" (~line 1871), `gokt.yaml` block (~line 1864), ADR-0045; `../gokotlinDocs/src/content/docs/reference/agents.md` |

## Goal
A user can make, depend on and publish a gokotlin library from the docs site alone, and `reference/agents.md` states every rule that changed in P-146 .. P-168.

## Scope
- in: new docs site page (e.g. `start/libraries.md` or `guide/libraries.mdx`, add to the sidebar): what a library is (gokotlin project without `fun main`), `dependencies:` with `- path:` and `- module: <go module>@<version>`, how a library is published (a tagged Go module whose zip carries the Kotlin sources), version selection (MVS, `path:` as a `replace`), boundary errors (`internal`, duplicate packages, `fun main` in a library, `import go.<module>` of a gokotlin dependency), what is not supported yet (resources, `bind.extra`, `build.tags` of a library), IDE (read-only source roots). One runnable example verified against `tests/e2e/library_dependency`. Link from `start/project-layout.md` and `reference/agents.md`.
- in: a "Several programs" section on the same page (or its own page `start/multi-program.md`): one project has one `fun main` (GK-002, by design), so a repo with several binaries is laid out as
  1. **recommended:** one gokotlin library project with the shared code plus one small app project per binary, each `dependencies: - path: ../core`, each with its own `program:` name; show the directory tree, the three `gokt.yaml` files, the `go.mod` module paths, how to build / run / test all of them (`gokt build` per project, or a shell loop), and an optional `go.work` at the root so Go tooling and the IDE see all modules;
  2. **Gradle workspace (P-169):** `gokt init --workspace`, `gokt add lib core`, `gokt add app app-a --uses core`, what the commands write into `settings.gradle.kts` / `go.work`, `./gradlew :app-a:goktRun`, `./gradlew goktTest` over all; this is the layout to present first when P-169 is done; plus growing an existing project with `gokt add` (P-170: the project stays the root, `gokt add lib core` to extract shared code);
  3. **one binary, subcommands:** a single `fun main(args: Array<String>)` dispatching on `args[0]` (`when`), for tools that ship as one executable (genki's shape);
  4. when to choose which (separate binaries vs one binary, shared code, release), and that a `programs:` list in one project is not supported (note GK-002).
  Each layout built end to end in a temp dir as verification (both the plain `gokt` and the Gradle variant); keep the example minimal (a `core` library with one function, `app-a`, `app-b`).
- in: `reference/agents.md` refresh, one terse line each, for: `Array.slice(range literal)` (P-146); defined Go func types nilable, `vararg` elements nullable (P-154, P-164); override type checks enforced (P-155); inline members of generic classes, reified `as T` / `as? T` (P-156, P-157); constructible named Go map / slice types (P-158); test declarations not visible across packages (P-159); `(T, error)` non-null and `bind.nonNull` (P-160); stdlib additions (P-161); `go.*` vs `gokotlin.*` names (P-162); type keeps its name on a clash (P-163); `import go.x.pkg` error (P-165); `[]byte` is `ByteArray` (P-166); `gokt run` exit code (P-167); `gokt.yaml` keys (P-168). Check each against the ticket's completion note, not this list.
- in: `docs/dialect.md` only where the docs site page reveals a gap.
- out: changes to behaviour.

## Acceptance criteria
- [ ] new page builds, is in the sidebar, its example verified by building it
- [ ] the multi-program layouts 1-3 are each built and run in a temp dir (commands and output in the completion note); `reference/agents.md` gets a short "several programs" entry pointing at the page
- [ ] `reference/agents.md` covers every item above that is done; items still open are not described as working
- [ ] `(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)` ran, `documentation-static/` current
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
