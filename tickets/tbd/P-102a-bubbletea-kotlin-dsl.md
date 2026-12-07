# P-102a · Kotlin DSL over Bubble Tea, Lip Gloss and Bubbles, Rosé Pine theme

| Field | Value |
|---|---|
| Stage / WP | post-POC, part of P-102 |
| Depends on | P-102 (spike, ADR-0040 accepted) |
| Route | scout |
| Spec | ADR-0040 (DSL section), ADR-0038 (all-inline rule, if the DSL later moves to `stdlib/ext`) |

## Goal
A small, idiomatic Kotlin DSL that makes Bubble Tea programs read like Kotlin, compiles to the Go a Charm user would write, and can be exported later as its own library.

## Scope
- in: package `gokotlin.tui` in `launcher/src/main/kotlin/tui/` (no imports of launcher code):
  - program and model: `tuiProgram(initial) { init { }; update { msg -> when (msg) { key("q", "ctrl+c") -> quit(); ... } }; view { ... } }` or a `TuiModel` base the ADR fixes; commands (`cmd { }`, `batch`, `tick(d)`), quitting, alt screen opt-in;
  - styles: `style { foreground(RosePine.iris); bold(); padding(0, 1) }` over Lip Gloss, layout helpers (`joinVertical`, `joinHorizontal`, boxes, tables);
  - components from Bubbles with Kotlin builders: spinner, progress (with percent and label), text input, list / select prompt (single and multi), confirm prompt, viewport for long help;
  - ready-made one-call helpers for non-TUI code: `select(title, options)`, `confirm(question)`, `input(prompt)`, `withSpinner(label) { work }`, `progress(total) { step -> }`, each with the plain-mode fallback of ADR-0040 (no TTY: numbered prompt on stdin, or the default with `--yes`);
  - `RosePine` theme object (main + dawn, adaptive), semantic roles (error = love, warning = gold, success = pine, info = foam, accent = iris, muted).
- out: launcher features (P-102b, P-102c); publishing the DSL as a separate module (follow-up ticket when the owner wants it)

## Acceptance criteria
- [ ] DSL compiles with the checkout's compiler; generated Go readable (no `rt` wrappers where a direct Charm call exists), `gofmt`/`go vet` clean
- [ ] a demo command (hidden, e.g. `gokt tui-demo`) shows every component; manual check described in the completion note
- [ ] plain-mode fallbacks covered by launcher tests (`launcher/src/test`, kotlin.test), `launcherCheck` green and byte-identical comparisons with the JVM CLI unchanged
- [ ] KDoc on every public declaration; a short `launcher/src/main/kotlin/tui/README.md` (usage, export notes)
- [ ] docs: `docs/dialect.md` only if a language/interop rule changed; interop findings as Q rows
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
