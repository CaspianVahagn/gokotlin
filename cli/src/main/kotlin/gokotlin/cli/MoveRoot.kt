package gokotlin.cli

import gokotlin.driver.ProjectConfig
import java.nio.file.Files
import java.nio.file.Path

/**
 * `gokt add app|lib <name> --move-root <dir>` (P-174): the root project of a single-project build moves into `<dir>/`, so that the root becomes a workspace (P-169) before the new
 * project is added next to it. [plan] computes every move and every rewritten file first; a problem is a refusal that writes nothing (as P-170).
 *
 * What moves: `go.mod`, `go.sum`, `gokt.yaml`, `api.txt`, the top directory of `source` and `test` (`src`), `gen/` and `build/`. What is rewritten: relative `replace` targets of the
 * moved `go.mod` and the `source:`, `test:` and `path:` values of the moved `gokt.yaml` (one `../` more, or none for a path into the project); the `path:` dependencies and relative `replace`s
 * of the other Go modules below the root (the projects of the build) that point at the root project (`path: ..` is `path: ../<dir>`); relative `file("...")` paths of the build script; the `gokt*` tasks of `.run/`
 * (`:<dir>:goktRun`; `goktRun.run.xml` is `<dir>-goktRun.run.xml`); anchored `.gitignore` patterns of moved entries (a copy below `/<dir>/`); the root `build.gradle.kts` (split: the root
 * declares the plugin with `apply false`, `<dir>/build.gradle.kts` is the old script applying it without a version); `gradle.properties` (`gokt.modulePrefix`: the old module path); `go.work`
 * (`use .` is `use ./<dir>`). Everything else stays in the root (README, licence, the wrapper, `settings.gradle.kts`, `.idea/`).
 *
 * The files are moved with the file system, not `git mv`: git keeps no rename metadata (`git add -A` records the moves as renames), and gokt leaves the index alone.
 * Plain string scanning (no regular expressions), so that the native launcher (`launcher/src/main/kotlin/MoveRoot.kt`) is a line-by-line port with the same files and texts (`launcherCheck`).
 */
object MoveRoot {
    /** What the move does: [moves] (entries below the root, in this order) go into [dir]; then [writes] (path below the root -> text) are written and [deletes] removed; [rewritten] for the report. */
    class Plan(val dir: String, val moves: List<String>, val writes: LinkedHashMap<String, String>, val deletes: List<String>, val rewritten: List<String>)

    private const val PLUGIN_ID_CALL = "id(\"${BuildFiles.PLUGIN_ID}\")"
    private const val ALIAS_CALL = "alias(libs.plugins."

    private fun read(p: Path): String = if (Files.isRegularFile(p)) Files.readString(p) else ""

    /** The plan of moving the root project of the build at [root] into [dir], or the problem that refuses it. [module] is the module path of the root's `go.mod`. */
    fun plan(root: Path, dir: String, module: String): Pair<Plan?, String?> {
        if (!Files.isRegularFile(root.resolve("go.mod"))) return Pair(null, "--move-root moves the root project, and $root has no go.mod: the root of this build is no project (gokt add adds the project without --move-root)")
        Add.nameProblem(dir, false)?.let { return Pair(null, "--move-root $it") }
        if (Files.exists(root.resolve(dir))) return Pair(null, "--move-root $dir: $dir exists in $root: pick another directory")
        val yaml = read(root.resolve(ProjectConfig.FILE))
        val top = ArrayList<String>()
        for (key in listOf("source", "test")) {
            val v = yamlScalar(yaml, key) ?: if (key == "source") ProjectConfig.DEFAULT_SOURCE else ProjectConfig.DEFAULT_TEST_SOURCE
            val first = BuildFiles.normalizeDir(v).substringBefore("/")
            if (first == "." || first.isEmpty() || first == "/") return Pair(null, "--move-root: $key: $v is the root directory itself, which cannot move into $dir/; move the sources into a directory first")
            if (first != "..") top.add(first)
        }
        // the entries of the project: the ones that exist move, and paths into any of them (gen/ and build/ of a later build too) are the project's
        val owned = (listOf("go.mod", "go.sum", ProjectConfig.FILE, "api.txt") + top + listOf("src", "gen", "build")).distinct()
        val moved = owned.filter { Files.exists(root.resolve(it)) }
        // Go code of the root module outside the moved entries would be left outside every module
        val entries = Files.list(root).use { s -> s.map { it.fileName.toString() }.sorted().toList() }
        for (e in entries) {
            if (e.startsWith(".") || e in owned || e == "gradle") continue
            val go = firstGoFile(root, e) ?: continue
            return Pair(null, "--move-root: $go is Go code of the root module, which gokt does not move (it moves ${moved.joinToString(", ")}): move the root project by hand")
        }
        val newBase = root.resolve(dir)
        val writes = LinkedHashMap<String, String>()
        val rewritten = ArrayList<String>()
        fun put(path: String, old: String, text: String) {
            if (text == old) return
            writes[path] = text
            rewritten.add(path)
        }

        // the build script: the root declares the plugin once (apply false), the project gets the old script
        val build = read(root.resolve("build.gradle.kts"))
        if (build.isEmpty()) return Pair(null, problemOfBuild(build))
        val split = splitBuild(build, read(root.resolve("gradle/libs.versions.toml"))) ?: return Pair(null, problemOfBuild(build))
        writes["build.gradle.kts"] = split.first
        rewritten.add("build.gradle.kts")
        writes["$dir/build.gradle.kts"] = rewriteFileCalls(split.second) { remap(root, dir, owned, root, newBase, it, false) }
        rewritten.add("$dir/build.gradle.kts")

        // the moved go.mod and gokt.yaml
        val goMod = read(root.resolve("go.mod"))
        put("$dir/go.mod", goMod, rewriteGoModReplaces(goMod) { remap(root, dir, owned, root, newBase, it, true) })
        put("$dir/${ProjectConfig.FILE}", yaml, rewriteYamlPaths(yaml, true) { remap(root, dir, owned, root, newBase, it, false) })

        // the other Go modules below the root (the projects of the build, also nested ones) that point at the root project
        for (p in modulesBelow(root, "", owned)) {
            val base = root.resolve(p)
            val pyaml = read(base.resolve(ProjectConfig.FILE))
            put("$p/${ProjectConfig.FILE}", pyaml, rewriteYamlPaths(pyaml, false) { remap(root, dir, owned, base, base, it, false) })
            val pmod = read(base.resolve("go.mod"))
            put("$p/go.mod", pmod, rewriteGoModReplaces(pmod) { remap(root, dir, owned, base, base, it, true) })
        }

        // .run/: the gokt tasks of the root are the project's now
        val deletes = ArrayList<String>()
        val runDir = root.resolve(".run")
        if (Files.isDirectory(runDir)) {
            val names = Files.list(runDir).use { s -> s.map { it.fileName.toString() }.filter { it.endsWith(".xml") }.sorted().toList() }
            for (n in names) {
                val text = read(runDir.resolve(n))
                if (!text.contains("GradleRunConfiguration")) continue
                val updated = rewriteRunConfiguration(text, dir)
                if (updated == text) continue
                val renamed = if (n == "goktRun.run.xml" || n == "goktDebug.run.xml") "$dir-$n" else n
                val target = if (renamed != n && renamed !in names) renamed else n
                writes[".run/$target"] = updated
                rewritten.add(".run/$target")
                if (target != n) deletes.add(".run/$n")
            }
        }

        // .gitignore: an anchored pattern of a moved entry gets a copy below /<dir>/
        val ignore = read(root.resolve(".gitignore"))
        put(".gitignore", ignore, gitignoreCopies(ignore, dir, owned))

        // gradle.properties: the prefix of the module paths of new projects (the root has no go.mod any more)
        val props = read(root.resolve("gradle.properties"))
        if (module.isNotEmpty() && props.split("\n").none { it.trim().startsWith("gokt.modulePrefix") }) {
            val nl = if (props.contains("\r\n")) "\r\n" else "\n"
            val block = Init.template("gradle.properties.workspace.tmpl", mapOf("MODULE" to module))
            val text = if (props.isEmpty()) block.removePrefix("\n") else (if (props.endsWith("\n")) props else props + nl) + block.replace("\n", nl)
            put("gradle.properties", props, text)
        }
        return Pair(Plan(dir, moved, writes, deletes, rewritten), null)
    }

    /** The first `.go` file of the entry [rel] of [root] (itself, or below it in sorted order), not looking into hidden directories, symbolic links and nested modules (a `go.mod`); null when there is none. */
    private fun firstGoFile(root: Path, rel: String): String? {
        val p = root.resolve(rel)
        if (Files.isSymbolicLink(p)) return null
        if (!Files.isDirectory(p)) return if (rel.endsWith(".go")) rel else null
        if (Files.isRegularFile(p.resolve("go.mod"))) return null
        val names = Files.list(p).use { s -> s.map { it.fileName.toString() }.sorted().toList() }
        for (n in names) {
            if (n.startsWith(".")) continue
            firstGoFile(root, "$rel/$n")?.let { return it }
        }
        return null
    }

    /** Does the move: [Plan.moves] into the new directory, then the writes and deletes. */
    fun apply(root: Path, plan: Plan) {
        val target = Files.createDirectories(root.resolve(plan.dir))
        for (m in plan.moves) Files.move(root.resolve(m), target.resolve(m))
        for ((path, text) in plan.writes) {
            val f = root.resolve(path)
            Files.createDirectories(f.parent)
            Files.writeString(f, text)
        }
        for (d in plan.deletes) Files.deleteIfExists(root.resolve(d))
    }

    /** `go.work` after the move: a `use .` (also `./`, also in a block) is `use ./<dir>`; every other byte is kept. */
    fun goWorkMoved(text: String, dir: String): String {
        val out = ArrayList<String>()
        var block = false
        for (raw in text.split("\n")) {
            val code = raw.substringBefore("//").trimEnd('\r').trim()
            if (block) {
                if (code == ")") block = false
                else if (code.isNotEmpty() && BuildFiles.normalizeDir(code) == ".") {
                    val at = raw.indexOf(code)
                    out.add(raw.substring(0, at) + "./$dir" + raw.substring(at + code.length))
                    continue
                }
            } else if (code == "use (" || code == "use(") {
                block = true
            } else if (code.startsWith("use ") && BuildFiles.normalizeDir(code.substring(4)) == ".") {
                val at = raw.indexOf(code)
                out.add(raw.substring(0, at) + "use ./$dir" + raw.substring(at + code.length))
                continue
            }
            out.add(raw)
        }
        return out.joinToString("\n")
    }

    // ---- the text rewrites, each keeping every other byte

    /** The scalar value of the top-level key [key] of a `gokt.yaml` [text] (quotes removed), or null. */
    private fun yamlScalar(text: String, key: String): String? {
        for (raw in text.split("\n")) {
            val line = raw.trimEnd('\r')
            if (!line.startsWith("$key:")) continue
            val v = BuildFiles.splitComment(line.substring(key.length + 1)).first.trim().trim('"', '\'')
            return if (v.isEmpty()) null else v
        }
        return null
    }

    /** [text] of a `gokt.yaml` with the values of `path:` items (with [own] also the top-level `source:` and `test:`) replaced where [map] gives a new one; quotes and comments kept. */
    fun rewriteYamlPaths(text: String, own: Boolean, map: (String) -> String?): String {
        val lines = text.split("\n").toMutableList()
        for (i in lines.indices) {
            val raw = lines[i]
            val cr = if (raw.endsWith("\r")) "\r" else ""
            val line = raw.removeSuffix("\r")
            val trimmed = line.trimStart()
            val item = trimmed.removePrefix("-").trimStart()
            // `source:` / `test:` at the top level, `path:` of a dependencies item (`- path: x`, or indented)
            val keyAt = if (own && (line.startsWith("source:") || line.startsWith("test:"))) line.indexOf(':') + 1
                else if (item.startsWith("path:") && (trimmed.startsWith("-") || trimmed != line)) line.indexOf("path:") + 5
                else -1
            if (keyAt < 0) continue
            val parts = BuildFiles.splitComment(line.substring(keyAt))
            val value = parts.first
            val v = value.trim()
            val quoted = v.length >= 2 && (v[0] == '"' || v[0] == '\'') && v[v.length - 1] == v[0]
            val bare = if (quoted) v.substring(1, v.length - 1) else v
            if (bare.isEmpty()) continue
            val mapped = map(bare) ?: continue
            val q = if (quoted) v.substring(0, 1) else ""
            val lead = value.substring(0, value.length - value.trimStart().length)
            val trail = value.substring(value.trimEnd().length)
            lines[i] = line.substring(0, keyAt) + lead + q + mapped + q + trail + parts.second + cr
        }
        return lines.joinToString("\n")
    }

    /** [text] of a `go.mod` with the file-system targets of its `replace` lines (single and in blocks) replaced where [map] gives a new one. */
    fun rewriteGoModReplaces(text: String, map: (String) -> String?): String {
        val lines = text.split("\n").toMutableList()
        var block = false
        for (i in lines.indices) {
            val code = lines[i].substringBefore("//").trimEnd('\r').trim()
            if (block) {
                if (code == ")") {
                    block = false
                    continue
                }
            } else if (code == "replace (" || code == "replace(") {
                block = true
                continue
            } else if (!code.startsWith("replace ")) {
                continue
            }
            if (!code.contains("=>")) continue
            val words = code.substringAfter("=>").replace("\t", " ").split(" ").filter { it.isNotEmpty() }
            if (words.size != 1) continue // a module with a version
            val t = words[0]
            if (!(t.startsWith("./") || t.startsWith("../") || t == "." || t == ".." || t.startsWith("/"))) continue
            val mapped = map(t) ?: continue
            val arrow = lines[i].indexOf("=>")
            val at = lines[i].indexOf(t, arrow)
            lines[i] = lines[i].substring(0, at) + mapped + lines[i].substring(at + t.length)
        }
        return lines.joinToString("\n")
    }

    /**
     * [text] with the string literals of the project-relative `file("...")` calls (`file(`, `project.file(`, `projectDirectory.file(`) replaced where [map] gives a new path; another
     * receiver (`rootProject.file(`, `buildDirectory.file(`), a longer name (`myfile(`) and a `$` template stay.
     */
    fun rewriteFileCalls(text: String, map: (String) -> String?): String {
        val sb = StringBuilder()
        var i = 0
        while (true) {
            val at = text.indexOf("file(\"", i)
            if (at < 0) break
            val start = at + 6
            val end = text.indexOf("\"", start)
            val prev = if (at > 0) text[at - 1] else ' '
            val other = isLetter(prev) || (prev >= '0' && prev <= '9') || prev == '_' ||
                (prev == '.' && !text.substring(0, at).endsWith("project.") && !text.substring(0, at).endsWith("projectDirectory.")) ||
                text.substring(0, at).endsWith("rootProject.")
            if (end < 0 || other) {
                sb.append(text.substring(i, start))
                i = start
                continue
            }
            val v = text.substring(start, end)
            val mapped = if (v.isEmpty() || v.contains("$")) null else map(v)
            sb.append(text.substring(i, start)).append(mapped ?: v)
            i = end
        }
        sb.append(text.substring(i))
        return sb.toString()
    }

    private fun isLetter(c: Char): Boolean = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')

    /** An IntelliJ Gradle run configuration [text] whose `gokt*` tasks are the project's: `goktRun` is `:<dir>:goktRun`, a configuration named `goktRun` is `<dir> goktRun` (as `gokt add` names them). */
    fun rewriteRunConfiguration(text: String, dir: String): String {
        val marker = "<option value=\"gokt"
        val sb = StringBuilder()
        var i = 0
        while (true) {
            val at = text.indexOf(marker, i)
            if (at < 0) break
            val nameStart = at + 15
            var j = nameStart
            while (j < text.length && isLetter(text[j])) j++
            sb.append(text.substring(i, nameStart))
            if (text.startsWith("\" />", j)) sb.append(":$dir:")
            i = nameStart
        }
        sb.append(text.substring(i))
        val s = sb.toString()
        val tag = s.indexOf("<configuration ")
        if (tag < 0) return s
        val close = s.indexOf(">", tag)
        val name = s.indexOf(" name=\"gokt", tag)
        if (name < 0 || close < 0 || name > close) return s
        val vs = name + 7
        var k = vs
        while (k < s.length && isLetter(s[k])) k++
        if (k >= s.length || s[k] != '"') return s
        return s.substring(0, vs) + "$dir " + s.substring(vs)
    }

    /**
     * Where [path] (as written in a file of the directory [base] before the move) points after the move of the entries [moved] of [root] into `<root>/<dir>`, written from [newBase], the
     * directory of that file after the move; null when the text stays. A relative path stays relative (with [goPath] it starts with `./` or `../`, as a `replace` of `go.mod` must), an
     * absolute one absolute.
     */
    fun remap(root: Path, dir: String, moved: List<String>, base: Path, newBase: Path, path: String, goPath: Boolean): String? {
        val p = path.replace('\\', '/')
        val absolute = p.startsWith("/")
        val target = (if (absolute) Path.of(p) else base.resolve(p)).normalize()
        val newTarget = movedTo(root, dir, moved, target)
        if (newTarget == target && base == newBase) return null
        if (absolute) return if (newTarget == target) null else newTarget.toString()
        var rel = newBase.relativize(newTarget).toString().replace('\\', '/')
        if (rel.isEmpty()) rel = "."
        val out = if (rel == "." || rel == ".." || rel.startsWith("../")) (if (goPath && rel == ".") "./" else rel)
            else if (goPath || p.startsWith("./")) "./$rel" else rel
        return if (out == p) null else out
    }

    private fun movedTo(root: Path, dir: String, moved: List<String>, t: Path): Path {
        if (t == root) return root.resolve(dir)
        if (!t.startsWith(root)) return t
        val rel = root.relativize(t)
        return if (rel.getName(0).toString() in moved) root.resolve(dir).resolve(rel) else t
    }

    /**
     * The directories below [root] (relative, `/`, in sorted walk order) that hold a `go.mod`: the other projects of the build, also nested ones (`examples/x`) and ones that the settings
     * place with `projectDir`. Hidden directories, symbolic links, `gen/`, `build/` and the entries [owned] by the moved project at the top are not looked into.
     */
    fun modulesBelow(root: Path, rel: String, owned: List<String>): List<String> {
        val out = ArrayList<String>()
        val dir = if (rel.isEmpty()) root else root.resolve(rel)
        val names = Files.list(dir).use { s -> s.map { it.fileName.toString() }.sorted().toList() }
        for (n in names) {
            if (n.startsWith(".") || n == "gen" || n == "build" || (rel.isEmpty() && (n in owned || n == "gradle"))) continue
            val r = if (rel.isEmpty()) n else "$rel/$n"
            val p = root.resolve(r)
            if (Files.isSymbolicLink(p) || !Files.isDirectory(p)) continue
            if (Files.isRegularFile(p.resolve("go.mod"))) out.add(r)
            out.addAll(modulesBelow(root, r, owned))
        }
        return out
    }

    /** [text] of a `.gitignore` with a copy below `/<dir>/` after each anchored pattern of a moved entry (`/gen/`, `src/x.txt`); unanchored ones (`gen/`) match there already. */
    fun gitignoreCopies(text: String, dir: String, moved: List<String>): String {
        val lines = text.split("\n")
        val have = lines.map { it.trimEnd('\r').trim() }
        val out = ArrayList<String>()
        for (raw in lines) {
            out.add(raw)
            val line = raw.trimEnd('\r').trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val neg = line.startsWith("!")
            val body = line.removePrefix("!")
            val anchored = body.startsWith("/") || body.trimEnd('/').contains("/")
            if (!anchored) continue
            val rel = body.removePrefix("/")
            if (rel.substringBefore("/") !in moved) continue
            val copy = (if (neg) "!" else "") + "/$dir/$rel"
            if (copy !in have) out.add(copy + if (raw.endsWith("\r")) "\r" else "")
        }
        return out.joinToString("\n")
    }

    /**
     * The root and the project build script of the root script [build]: the root declares only the gokotlin plugin, with `apply false`; the project gets [build] whose plugin line applies
     * it without a version. The line is `id("io.github.caspianvahagn.gokotlin")` with a literal version or none, or `alias(libs.plugins.<x>)` of a version catalog entry ([catalog]) that
     * names the plugin, which becomes the `id(...)` line. Null when the script cannot be split safely: not exactly one such line, an `apply false` there already, a version that is not a
     * literal, other code after it on the line (but a closing `}`), or an `allprojects` / `subprojects` block (it belongs to the root).
     */
    fun splitBuild(build: String, catalog: String): Pair<String, String>? {
        if (build.contains("allprojects") || build.contains("subprojects")) return null
        val lines = build.split("\n")
        val found = ArrayList<Int>()
        for (i in lines.indices) {
            val code = lines[i].substringBefore("//")
            if (code.contains(PLUGIN_ID_CALL)) {
                found.add(i)
                continue
            }
            val a = code.indexOf(ALIAS_CALL)
            if (a < 0) continue
            val close = code.indexOf(")", a)
            if (close > a && aliasNamesPlugin(catalog, code.substring(a + ALIAS_CALL.length, close).trim())) found.add(i)
        }
        if (found.size != 1) return null
        val i = found[0]
        val cr = if (lines[i].endsWith("\r")) "\r" else ""
        val line = lines[i].removeSuffix("\r")
        if (line.contains("apply false") || line.contains("apply(false)")) return null
        val code = line.substringBefore("//")
        val comment = line.substring(code.length)
        fun rest(s: String): Boolean = s.trim().isEmpty() || s.trim() == "}"
        val rootLine: String
        val projectLine: String
        val at = code.indexOf(PLUGIN_ID_CALL)
        if (at >= 0) {
            val after = code.substring(at + PLUGIN_ID_CALL.length)
            if (rest(after)) {
                rootLine = "$PLUGIN_ID_CALL apply false"
                projectLine = line
            } else {
                val t = after.trimStart()
                if (!t.startsWith("version")) return null
                val lit = t.substring(7).trimStart()
                if (!lit.startsWith("\"")) return null
                val close = lit.indexOf("\"", 1)
                if (close < 0) return null
                val version = lit.substring(1, close)
                if (version.isEmpty() || version.contains("$") || !rest(lit.substring(close + 1))) return null
                rootLine = "$PLUGIN_ID_CALL version \"$version\" apply false"
                projectLine = code.substring(0, at + PLUGIN_ID_CALL.length) + lit.substring(close + 1) + comment
            }
        } else {
            val a = code.indexOf(ALIAS_CALL)
            val close = code.indexOf(")", a)
            if (!rest(code.substring(close + 1))) return null
            rootLine = code.substring(a, close + 1) + " apply false"
            projectLine = code.substring(0, a) + PLUGIN_ID_CALL + code.substring(close + 1) + comment
        }
        val root = "// The gokotlin plugin of every project of this workspace: declared here once, each project applies it without a version (gokt add --move-root wrote this file).\n" +
            "plugins {\n    $rootLine\n}\n"
        val project = lines.toMutableList()
        project[i] = projectLine + cr
        return Pair(root, project.joinToString("\n"))
    }

    /** True when the version catalog [catalog] has an entry for the accessor `libs.plugins.<alias>` (`a.b` is the key `a-b`, `a.b` or `a_b`) that names the gokotlin plugin. */
    private fun aliasNamesPlugin(catalog: String, alias: String): Boolean {
        for (raw in catalog.split("\n")) {
            if (!raw.contains(BuildFiles.PLUGIN_ID)) continue
            val line = raw.trim().removePrefix("\"")
            for (key in listOf(alias.replace('.', '-'), alias, alias.replace('.', '_'))) {
                if (!line.startsWith(key)) continue
                if (line.substring(key.length).removePrefix("\"").trimStart().startsWith("=")) return true
            }
        }
        return false
    }

    private fun problemOfBuild(build: String): String =
        "--move-root: build.gradle.kts cannot be split safely (gokt splits a root script that applies the gokotlin plugin on one line, by id with a literal version or none, or by a version catalog alias, and has no allprojects / subprojects block): " +
            "move by hand, or make the root build.gradle.kts declare plugins { $PLUGIN_ID_CALL version \"...\" apply false } and the project's build.gradle.kts apply $PLUGIN_ID_CALL without a version" +
            (if (build.isEmpty()) " (there is no build.gradle.kts in the root)" else "")
}
