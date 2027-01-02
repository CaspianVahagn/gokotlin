# gokotlin release pipeline (genki)

This directory is the release pipeline of gokotlin: the gate and steps 3 to 7 of `docs/release.md`, each stage in a temporary Docker container. A genki Sentinel builds the agent from it and runs it.

## Versions

There are two, and only the first is yours to choose per release.

| What | Where it is set |
|---|---|
| The gokotlin version to release | the run parameter `version`, for example `0.18.0-alpha`. It is given when the run starts, over the API, the CLI or the TUI |
| The agent | nowhere: it has no version tag. The Sentinel identifies it by a hash of `.genki/` in the released commit and builds a new one when that directory changes |

The version of the genki library the agent uses is the `module:` line in `gokt.yaml`.

## Define a new version

1. In `CHANGELOG.md`, move the `## Unreleased` entries under a new heading `## vX.Y.Z (date)`. This section becomes the text of the GitHub release; a release without it is refused.
2. Commit and push to `master`. The pipeline releases the head of `master` on GitHub, not your local checkout.
3. Start a run with `version` = `X.Y.Z` (`X.Y.Z-pre` for a pre-release). A leading `v` is accepted and removed. The TUI shows the suggested version in the field.

Do not edit `gokt.version` or `pluginVersion`, and do not create tags: the pipeline does both. A version whose tags exist already is refused.

The agent compares `version` with the release tags on GitHub before the run starts (`src/main/kotlin/Versions.kt`):

- **Suggestion**: the version of the newest section in `CHANGELOG.md` when it is not released yet, else the next patch version with the same suffix (`0.22.8-alpha` gives `0.22.9-alpha`).
- **Check**: a version that is not higher than the latest release is refused, also in a dry run.

## Parameters

| Name | Default | Meaning |
|---|---|---|
| `version` | none, required; a version is suggested | the version to release |
| `dryRun` | `false` | `true`: everything up to the release files, nothing is pushed or published, no approval |
| `skipTests` | `false` | `true`: skips the gate and the plugin tests; only with `dryRun` = `true`, a release refuses it |

All values are strings, also `"true"` and `"false"`.

## The gate

A run with `dryRun` = `true` is the gate of `docs/release.md` step 1 on the head of `master`: nothing is published and no secret is needed. The sample projects (goktmark, nats-gokt, gokt-mqqt, gokt-realword, eva, gokt-1brc) are not part of it: build them by hand before a release.

## The Go proxy

The stage `goproxy` is optional: it asks the Go proxy and the checksum database for `rt`, `bind` and `gokt` once, which makes them fetch the release, and does not wait. That takes them up to 45 minutes. What is not served yet is a warning in the log of the stage, the run still succeeds. Check it later with `scripts/goproxy-prewarm.sh vX.Y.Z`.

## Before the first run

On the Sentinel (`genki tui`, as admin):

- the repo `gokotlin`: this repository's URL, branch `master`, agent source `build`
- the secret `GITHUB_TOKEN` for that repo, bound to it: a GitHub token with write access to the repository contents. A dry run does not need it
- the approval of the agent: after every change of the code in this directory an admin reviews and approves it once (`genki tui`, or `genki agent reviews gokotlin`). Until then a run waits, 24 hours at most
- a repo token (Repos, `o`, then `a`). It is shown once

## Start a release over the API

Needs `bash`, `curl` and `jq`.

```bash
export GENKI_URL=http://127.0.0.1:9307
read -rsp 'repo token: ' GENKI_TOKEN && export GENKI_TOKEN

# the token goes in through a file descriptor, so it does not show up in the process list
api() { curl -sS --fail-with-body -H @<(printf 'Authorization: Bearer %s' "$GENKI_TOKEN") -H 'Content-Type: application/json' "$@"; }

REPO=$(api "$GENKI_URL/api/repos" | jq '.[] | select(.name == "gokotlin") | .id')

# a dry run; for the real release leave out dryRun
RUN=$(api -X POST "$GENKI_URL/api/repos/$REPO/runs" \
  -d '{"params": {"version": "0.18.0-alpha", "dryRun": "true"}}' | jq .number)
echo "run $RUN"
```

Follow it:

```bash
api "$GENKI_URL/api/repos/$REPO/runs/$RUN" | jq -r '.run.status, .run.error, (.stages[] | "\(.name) \(.status)")'

# the log of one stage; from = the number of the last line you have
api "$GENKI_URL/api/repos/$REPO/runs/$RUN/stages/check/log?from=0&limit=1000" | jq -r '.lines[].l'

# cancel
api -X POST "$GENKI_URL/api/repos/$REPO/runs/$RUN/cancel"
```

The run is over when its status is `Succeeded`, `Failed`, `Errored`, `Cancelled` or `TimedOut`. A full run takes well over an hour; most of it is the gate (`check`, `go-modules`, `e2e`, `gradle-plugin`, `release-dry-run`).

## Approve

A real release stops before anything is public, with the status `WaitingInput`. Everything after the approval is public and cannot be taken back.

The pipeline allows one-time approve tokens (`allowApproveTokens()`): a run that an admin's token was given to does not wait here and publishes as soon as the gate has passed. The token is for one run of this repo and is valid until that run succeeds, 24 hours at most.

A repo token cannot approve (403). Use `genki tui`: open the run and press `y` or `n`. Over the API it takes the login of a maintainer or admin:

```bash
read -rp 'user: ' U; read -rsp 'password: ' P
GENKI_TOKEN=$(jq -n --arg u "$U" --arg p "$P" '{username: $u, password: $p, label: "approve"}' \
  | curl -sS --fail-with-body -H 'Content-Type: application/json' -d @- "$GENKI_URL/api/auth/token" | jq -r .token)
unset P

INPUT=$(api "$GENKI_URL/api/repos/$REPO/runs/$RUN" | jq '.inputs[0].id')
api -X POST "$GENKI_URL/api/repos/$REPO/runs/$RUN/input/$INPUT" -d '{"approve": true}'
```

## The same with the CLI

`genki run` starts the run, prints its log and exits 0 only when it succeeded. It reads `GENKI_URL` and `GENKI_TOKEN`:

```bash
genki run gokotlin --param version=0.18.0-alpha --param dryRun=true
```

## When a run fails

- Before `push-master`: nothing was published. Fix the cause and start a new run with the same version.
- After it: look at which tags were pushed. If there are any, finish by hand with steps 4 to 7 of `docs/release.md`; a new run refuses a version whose tags exist.
