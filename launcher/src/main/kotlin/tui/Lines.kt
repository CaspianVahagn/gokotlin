package gokotlin.tui

import go.bufio.Scanner
import go.bufio.newScanner
import go.fmt.fprint
import go.fmt.fprintln
import go.io.Reader
import go.io.Writer

/**
 * The plain prompts: numbered choices and lines read from [input] and written to [out], with no escape sequence. Used when the user gave `--plain` on a
 * terminal, and by every helper when nobody can answer (then the prompts are not asked, the defaults are taken).
 * Reading ends at the end of the input: the default is taken, so a prompt never blocks a script.
 */
class Lines(input: Reader?, private val out: Writer?) {
    private val scanner: Scanner = newScanner(input)!!

    /** Prints one line. */
    fun say(text: String) {
        fprintln(out, text)
    }

    private fun readLine(): String? = if (scanner.scan()) scanner.text().trim() else null

    /** A numbered list; the number or Enter (the default, 1-based in the prompt) answers. Returns the zero-based index. */
    fun choose(title: String, labels: List<String>, default: Int): Int {
        say(title)
        for (i in labels.indices) say("  ${i + 1}) ${labels[i]}")
        while (true) {
            fprint(out, "Choose 1-${labels.size} [${default + 1}]: ")
            val answer = readLine() ?: return default
            if (answer.isEmpty()) return default
            val n = answer.toIntOrNull()
            if (n != null && n >= 1 && n <= labels.size) return n - 1
            say("not a number from 1 to ${labels.size}")
        }
    }

    /** A numbered list; several numbers separated by commas answer, Enter takes [defaults] (zero-based). Returns the zero-based indexes in the order of the list. */
    fun chooseMany(title: String, labels: List<String>, defaults: List<Int>): List<Int> {
        say(title)
        for (i in labels.indices) say("  ${i + 1}) ${labels[i]}")
        val shown = defaults.joinToString(",") { "${it + 1}" }
        while (true) {
            fprint(out, "Choose numbers 1-${labels.size} separated by commas [$shown]: ")
            val answer = readLine() ?: return defaults
            if (answer.isEmpty()) return defaults
            val picked = ArrayList<Int>()
            var valid = true
            for (part in answer.split(",")) {
                val n = part.trim().toIntOrNull()
                if (n == null || n < 1 || n > labels.size) valid = false else if (!picked.contains(n - 1)) picked.add(n - 1)
            }
            if (valid) return picked.sorted()
            say("not numbers from 1 to ${labels.size}")
        }
    }

    /** `title [Y/n]`; y / yes / n / no, Enter takes [default]. */
    fun yesNo(title: String, default: Boolean): Boolean {
        while (true) {
            fprint(out, "$title [${if (default) "Y/n" else "y/N"}]: ")
            val answer = readLine() ?: return default
            if (answer.isEmpty()) return default
            val low = answer.lowercase()
            if (low == "y" || low == "yes") return true
            if (low == "n" || low == "no") return false
            say("answer y or n")
        }
    }

    /** `title [default]: `; Enter takes [default]; a [check] message is printed and the line asked again. */
    fun line(title: String, default: String, check: ((String) -> String?)?): String {
        while (true) {
            fprint(out, if (default.isEmpty()) "$title: " else "$title [$default]: ")
            val answer = readLine() ?: return default
            val text = if (answer.isEmpty()) default else answer
            val message = if (check == null) null else check(text)
            if (message == null) return text
            say(message)
        }
    }
}
