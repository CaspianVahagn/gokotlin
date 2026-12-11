# P-236 · Binder: built-in never-nil list for well-known stdlib symbols, `[]byte` parameters accept null (GK-058, GK-063, GK-075)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | ADR-0048 (built-in `bind.nonNull` list), ADR-0009 rule 4, `stubgen/PackageStub`, `TypeMapper.nonNullResult` |

## Goal
Common Go stdlib calls need no `!!` and no `bind.nonNull` entry; Go's append-style `dst []byte` takes `null`.

## Scope
- in: extend ADR-0048's built-in list with symbols whose Go docs say they are never nil: `os.Stdin`/`Stdout`/`Stderr`, `encoding/base64.StdEncoding`/`URLEncoding`/`RawStdEncoding`/`RawURLEncoding` (and `encoding/base32` equivalents), `net/http.MaxBytesReader`, `crypto/hmac.New`, `net/http/httptest.NewRequest`/`NewRecorder`/`NewServer`, `bufio.NewScanner`/`NewReader`/`NewWriter`, `bytes.NewBuffer`/`NewReader`, `strings.NewReader`; the elements of `os.ReadDir` / `fs.ReadDir` results (`List<DirEntry>`, not `List<DirEntry?>`). GK-063: the server-side `http.Request.URL` field non-null if `bind.nonNull` can name fields (add field support `<path>.<Type>.<Field>` if missing). GK-075: a `[]byte` **parameter** is `ByteArray?` (nil is a valid Go slice; a non-null argument still fits).
- out: a general nil analysis of Go code.

## Acceptance criteria
- [ ] each new built-in entry cited with the Go doc sentence or constructor reason in ADR-0048's amendment; `docs/dialect.md` + docs site list updated
- [ ] `gcm.seal(null, nonce, plaintext, aad)`, `mac.sum(null)` compile and run; `rawURLEncoding.encodeToString(b)`, `stdin.name()`, `bufio.newScanner(stdin)` need no `!!` (golden or binder test)
- [ ] existing `!!` uses on these symbols still compile (an `Unnecessary non-null assertion` warning is fine)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
genki lists nine such symbols in two `gokt.yaml` files. Reproduced on master: `Only safe (?.) or non-null asserted (!!.) calls are allowed on a nullable receiver of type 'Encoding?'` / `'File?'`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
