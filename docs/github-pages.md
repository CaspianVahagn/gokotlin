# Publishing the documentation site

The documentation site is an Astro + Starlight project in the sibling directory `../gokotlinDocs` (not in this repository). Its static build is copied into `documentation-static/` in this repository, and GitHub Pages serves that folder from the `gh-pages` branch. There is no CI build.

The site lives at https://caspianvahagn.github.io/gokotlin/.

## Why a gh-pages branch

GitHub Pages "deploy from a branch" only serves the root (`/`) or `/docs` of a branch. `documentation-static/` on `master` cannot be the source, so `scripts/publish-docs.sh` splits that folder into its own history (`git subtree split`) and pushes it to `gh-pages`.

## One-time setup

In the repository settings on GitHub: Settings > Pages > Build and deployment > Source: "Deploy from a branch", Branch: `gh-pages`, folder: `/ (root)`. The first push of `gh-pages` (below) must happen before the branch appears in that list.

## Release loop

1. Edit the content in `../gokotlinDocs/src/content/docs/`, then build and copy:

   ```bash
   cd ../gokotlinDocs && pnpm run publish
   ```

   This runs `astro build` and copies `dist/` into `documentation-static/` (stale files are removed) and writes `.nojekyll`.

2. Commit the result in this repository:

   ```bash
   git add documentation-static && git commit -m "docs: publish site"
   ```

3. Publish the folder to the `gh-pages` branch:

   ```bash
   scripts/publish-docs.sh
   ```

   The script refuses to run while `documentation-static/` has uncommitted or untracked changes. Running it again with unchanged docs pushes the same commit.

## Code examples

Kotlin® examples on the guide and interop pages are compiled files, not hand-written blocks: `../gokotlinDocs/examples/<section>/<page>/<name>.kt` holds the source and `<name>.go` next to it the Go this compiler generates for it (`<name>.out` the program output, when there is one; a `<name>.resources/` directory is copied to `src/main/resources` for `@GoEmbed`). A page shows them with `<Example src="<section>/<page>/<name>" />` as the tabs `gokotlin.kt | result.go`. The details are in `../gokotlinDocs/README.md`.

```bash
mise exec -- ./gradlew :cli:installDist          # in this repository: the CLI the examples are compiled with
cd ../gokotlinDocs && pnpm run examples          # compile new or changed examples, write <name>.go / <name>.out
cd ../gokotlinDocs && pnpm run examples:check    # compile all afresh, fail when a stored file differs
```

A compiler change that alters generated Go shows up as a failing `examples:check`. Run it before `pnpm run publish`, then `pnpm run examples` and review the diff of the `.go` files: it is the user-visible effect of the change.

## Build prerequisites

The `@neo-grotesque` packages come from a private npm registry with a private certificate authority. `../gokotlinDocs/.npmrc` points the scope at that registry. Node does not read the system certificate store, so run installs and builds with `NODE_USE_SYSTEM_CA=1` (Node 24), or set `NODE_EXTRA_CA_CERTS` to the CA certificate file. A 401 or 404 from the registry means the access token is missing.

## Why `.nojekyll`

GitHub Pages runs Jekyll on a branch unless the root contains a `.nojekyll` file. Jekyll drops folders that start with an underscore, which would remove Astro's `_astro/` asset folder. `pnpm run publish` writes the file, and `documentation-static/` must keep it.
