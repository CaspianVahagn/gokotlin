package gokotlin.driver

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.TreeMap

/**
 * P-206 (Q552): the [SourceFacts] of the sources of a project, kept in one file next to the build digest (`build/gokt/source-facts`), so that loading the project layout parses
 * only the files whose content it has not seen: a `gokt build` with nothing to do does not create the IntelliJ application the parser needs, and an edit parses the edited file.
 *
 * An entry is keyed by the SHA-256 of the file's bytes, so a file that is moved, copied or touched without a change is a hit, and any changed byte is a miss. The file starts with
 * a header that names [FORMAT] and the toolchain ([facts]' `toolchain`: a compiler whose parser reads otherwise never sees the facts of another one) and ends with a line that
 * counts the entries. The cache never changes a result: a file that is missing, unreadable, of another toolchain, truncated or damaged in any way is no cache, its sources
 * are parsed. It is written (in full, to a temporary file that replaces the old one) only when something was parsed, with the entries of the current sources, sorted by
 * their hash: the same sources give the same bytes.
 */
object SourceFactsCache {
    /** Bump when [SourceFacts] or the way it is written changes (2: P-198e, [SourceFacts.extNames]). */
    const val FORMAT = 2

    /** The name of the cache file below the work directory (`build/gokt`). */
    const val FILE = "source-facts"

    /**
     * The facts of each of [sources], in their order: from [file] when it holds the content of the file now, else from [parse] (the text decoded as `Files.readString` does,
     * so malformed UTF-8 fails the same way). [toolchain] identifies the compiler. When anything was parsed, [file] is rewritten for [sources]; a failure to write is ignored.
     */
    fun facts(file: Path, toolchain: String, sources: List<Path>, parse: (String) -> SourceFacts = SourceFacts::of): Map<Path, SourceFacts> {
        val header = header(toolchain)
        val stored = read(file, header)
        val current = TreeMap<String, SourceFacts>()
        val out = LinkedHashMap<Path, SourceFacts>()
        var parsed = false
        for (f in sources) {
            val bytes = Files.readAllBytes(f)
            val hash = sha256(bytes)
            val facts = current[hash] ?: stored[hash] ?: parse(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()).also { parsed = true }
            current[hash] = facts
            out[f] = facts
        }
        if (parsed) { val _ = runCatching { write(file, header, current) } }
        return out
    }

    private fun header(toolchain: String) = "gokotlin source facts $FORMAT ${sha256(toolchain.toByteArray())}"

    /** The entries of [file] by content hash; empty when there is no file or it is not exactly what [write] wrote for [header]. */
    internal fun read(file: Path, header: String): Map<String, SourceFacts> {
        val lines = try { if (Files.isRegularFile(file)) Files.readAllLines(file) else return emptyMap() } catch (e: Exception) { return emptyMap() }
        if (lines.size < 2 || lines.first() != header || lines.last() != "end ${lines.size - 2}") return emptyMap()
        val out = HashMap<String, SourceFacts>() // lookups only
        for (line in lines.subList(1, lines.size - 1)) {
            val entry = try { decode(line) } catch (e: Exception) { null } ?: return emptyMap()
            out[entry.first] = entry.second
        }
        return out
    }

    private fun write(file: Path, header: String, entries: Map<String, SourceFacts>) {
        val text = StringBuilder(header).append('\n')
        for ((hash, facts) in entries) text.append(encode(hash, facts)).append('\n')
        text.append("end ${entries.size}\n")
        Files.createDirectories(file.parent)
        val tmp = file.resolveSibling("${file.fileName}.${ProcessHandle.current().pid()}.${System.nanoTime()}.tmp") // the permissions of any file of build/, not those of a temp file
        try {
            Files.writeString(tmp, text)
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    /**
     * `<hash>\t<package>\t<0|1>` and one `\t<I|Q>,<line>,<column>,<name>/<name>...` per `go.*` name, then one `\tE,<name>` per extension name (P-198e); the strings URL-encoded
     * (no tab, comma or slash in them).
     */
    private fun encode(hash: String, f: SourceFacts): String {
        val sb = StringBuilder(hash).append('\t').append(enc(f.packageName)).append('\t').append(if (f.declaresMain) '1' else '0')
        for (g in f.goNames) sb.append('\t').append(if (g.isImport) 'I' else 'Q').append(',').append(g.line).append(',').append(g.column).append(',').append(g.path.joinToString("/") { enc(it) })
        for (e in f.extNames) sb.append('\t').append("E,").append(enc(e))
        return sb.toString()
    }

    private fun decode(line: String): Pair<String, SourceFacts>? {
        val fields = line.split('\t')
        if (fields.size < 3 || fields[0].length != 64) return null
        val main = when (fields[2]) { "1" -> true; "0" -> false; else -> return null }
        val goNames = ArrayList<SourceFacts.GoName>()
        val extNames = ArrayList<String>()
        for (g in fields.drop(3)) {
            val p = g.split(',')
            if (p.size == 2 && p[0] == "E" && p[1].isNotEmpty()) { extNames += dec(p[1]); continue }
            if (p.size != 4 || p[0] !in setOf("I", "Q") || p[3].isEmpty() || extNames.isNotEmpty()) return null
            goNames += SourceFacts.GoName(p[3].split('/').map { dec(it) }, p[1].toInt(), p[2].toInt(), p[0] == "I")
        }
        return fields[0] to SourceFacts(dec(fields[1]), main, goNames, extNames)
    }

    private fun enc(s: String): String = URLEncoder.encode(s, StandardCharsets.UTF_8)
    private fun dec(s: String): String = URLDecoder.decode(s, StandardCharsets.UTF_8)

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
