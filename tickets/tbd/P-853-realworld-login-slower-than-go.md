# P-853 · gokt-realworld: login is 13 % slower than the original

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | - |

## Goal
Know why, and close the gap if it is in the generated code, the stdlib or `rt`.

## Scope
Measured 2026-12-30 with 0.22.3-alpha (`realworld-kmp/bench` in the showcase, 16 clients, 8 threads, 2 runs each, in turns): login 6,447 and 6,514 requests per second against 7,422 and 7,449 of the original Go program, CPU per request 245 against 210 microseconds. One article is 3 % faster than the original, the list 4 % slower, a new article equal. So it is in the path of login: decoding the body, the validation, one query, `generateToken`, the answer.

- in: profiles of both programs (`pprof -diff_base`), the same with `GOMAXPROCS=1`, where the noise is far smaller; allocations per request
- out: the single database connection, which both share

## Acceptance criteria
- [ ] the cause is named with numbers; fixed in gokt or in the port, or listed as a won't fix with the reason
- [ ] login within 0.05 of the original
- [ ] Definition of Done (CLAUDE.md) satisfied
