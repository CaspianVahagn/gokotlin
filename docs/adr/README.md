# Architecture decision records

Decisions that change or extend the locked plan (`gokotlin-implementation-plan.md` §2 and `docs/spec/00-decisions.md`) are recorded here.

## Rules

- File name: `NNNN-kebab-case-title.md`, where `NNNN` is a 4-digit number.
- Numbers are never renumbered. Copy `0000-template.md` and use the next free number.
- Never edit an accepted decision in place to change it. Write a new ADR and mark the old one `Superseded by NNNN`.
- Each ADR is linked from the ticket that needs it and from `docs/dialect.md` when user-visible behaviour changes.

## Index

| # | Title | Status | Ticket |
|---|---|---|---|
| 0001 | frontend-configuration | Accepted | S0-01 |
| 0002 | inheritance-lowering | Accepted | S3-06 |
| 0003 | generics | Accepted | S3-13 |
| 0004 | mutablelist-representation | Accepted | S2-03 |
| 0005 | casts | Accepted | S3-08 |
| 0006 | exception-hierarchy | Accepted | S4-01 |
| 0007 | pair-triple-in-rt | Accepted | S2-08 |
| 0008 | try-catch-closure | Accepted | S4-02 |
| 0009 | go-binding-stubs | Accepted | S5-04 |
| 0010 | ide-analysis-model | Accepted | S8-03 |
| 0011 | ide-debugging | Accepted (IDE answers pending user verification) | S8-08 |
| 0012 | intellij-plugin-debugger | Accepted (GUI checks pending user verification) | S8-09 |
| 0013 | go-blank-import-and-plain-named-types | Accepted | P-14 |
| 0014 | ide-modules-without-jdk | Accepted (GUI check pending user verification) | S8-13 |
| 0015 | nested-classes | Accepted | P-15 |
| 0016 | go-struct-tags | Accepted | P-20 |
| 0017 | class-model-gaps | Accepted | P-09 |
| 0018 | go-named-type-aliases-and-interface-supertypes | Accepted | P-11 |
| 0019 | nullable-collections | Accepted | P-22 |
| 0020 | string-index-char | Accepted | P-12 |
| 0021 | generics-representation-p17 | Accepted | P-17 |
| 0022 | v02-tooling-scope-and-identifiers | Accepted | S8-05 |
| 0023 | sequences | Accepted | P-06 |
| 0024 | map-keys-data-classes | Accepted | P-18 |
| 0025 | go-generics-transitive-binding | Accepted | P-19 |
| 0026 | gradle-plugin | Accepted | S8-06 |
| 0027 | debugger-integration | Accepted (GUI checks pending user verification) | S8-11 |
| 0028 | publishing-via-jitpack | Accepted | S8-10 |
| 0029 | coroutines-on-goroutines | Accepted | P-02 |
| 0030 | export-to-go | Accepted | P-01 |
| 0031 | kotlin-test-and-gokt-test | Accepted | P-45 |
| 0032 | warm-compiler-and-preanalysed-stdlib | Accepted | P-49, P-188, P-249 |
| 0033 | native-gokt-launcher | Accepted | P-51 |
| 0034 | go-version-range | Accepted | P-50 |
| 0035 | license-apache-2 | Accepted | Q221 |
| 0036 | bind-cache-key-without-go-sum | Accepted | P-87 |
| 0037 | release-tag-scheme-go-root-module | Accepted | P-89 |
| 0038 | stdlib-ext-sources | Accepted | P-98 |
| 0039 | go-native-concurrency-dsl | Accepted | P-99 |
| 0040 | launcher-tui-bubbletea | Accepted | P-102 |
| 0041 | embedded-resources-go-embed | Accepted | P-117 |
| 0042 | go-build-constraints | Accepted | P-126 |
| 0043 | hash-bucket-map | Accepted | P-25 |
| 0044 | collection-chain-fusion | Accepted | P-142 |
| 0045 | gokotlin-library-dependency | Accepted | P-145, P-183 |
| 0046 | go-struct-embedding | Accepted | P-153 |
| 0047 | name-clash-type-keeps-name | Accepted | P-163 |
| 0048 | non-null-go-results | Accepted | P-160 |
| 0049 | readable-file-modes | Accepted | P-181 |
| 0050 | reified-zero-value | Accepted | P-289 |
| 0051 | go-package-qualifier | Accepted | P-295 |
| 0052 | test-fixtures | Accepted | P-296 |
| 0053 | bytearray-view | Accepted | P-312 |
| 0054 | go-read-data-with-eof | Accepted | P-341 |
| 0055 | struct-values | Accepted | P-332 |
| 0056 | fixed-size-arrays | Accepted | P-380 |
| 0057 | closed-world-prod-build | Accepted (2026-12-19: `--prod` = PGO first, closed world deferred, P-401) | P-389 |
| 0058 | typecheck-generated-go | Accepted | P-426 |
| 0059 | kotlin-contract-where-go-has-no-rule | Accepted | P-474 |
| 0060 | ordered-map-and-arraydeque-types | Accepted (owner 2026-12-25), implemented | P-506, P-499 |
| 0061 | text-bytes-code-points-graphemes | Accepted (owner 2026-12-25), implemented except the character functions (P-500) | P-500, P-501, P-516..P-520 |
| 0062 | regex-is-go-regexp | Accepted (owner 2026-12-25) | P-515 |
| 0063 | format-of-constant-strings | Accepted (owner 2026-12-25) | P-504 |
| 0064 | one-body-per-collection-function | Accepted | P-497 |
| 0065 | names-of-builder-functions | Accepted (owner 2026-12-25) | P-544 |
| 0066 | structural-go-interfaces-in-stubs | Accepted | P-540 |
| 0067 | ide-model-without-gradle | Accepted (amended by P-683: the entity source) | P-465, P-683 |
| 0068 | any-pass-through-not-type-guessing | Accepted (owner 2026-12-27) | P-743 |
| 0069 | jvm-only-annotations | Accepted (owner 2026-12-29) | P-514 |
| 0070 | context-parameters-are-leading-go-parameters | Accepted (owner 2026-12-29: support them) | P-810 |
| 0071 | name-gokt-and-the-kotlin-trademark | Accepted (owner 2026-12-30) | P-850 |
