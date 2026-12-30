package gokotlin.tests.compare

import java.nio.file.Files
import java.nio.file.Path

/**
 * Makes the program of a finding small: many smaller programs are compiled and run at once, and the smallest that still has the finding goes on. [compare] runs programs in
 * builds (`prod` or not) and says what differs for each: [Builds.compare].
 */
class Reducer(private val compare: (List<Program>, List<Boolean>) -> Map<String, List<Outcome>>, private val generators: Map<String, Generator>) {
    /** One reduction. [tried] are the texts that did not have the finding, [steps] the edits that each worked alone in the last round. */
    private class Work(val finding: Finding, var best: Program, val generator: Generator) {
        val tried = HashSet<String>()
        var steps: List<Edit> = emptyList()
        var before: Node = best.tree
        /** Rounds without a smaller program. */
        var idle = 0
        var done = false
        val prod get() = finding.outcome.prod
    }

    private class Candidate(val work: Work, val program: Program, val edit: Edit?)

    /** Reduces the programs of [findings], of those with the same message only [SAME] of them, and writes `<program>-<build>.kt` and `.txt` into [out]. */
    fun reduce(findings: List<Finding>, programs: Map<String, Program>, out: Path) {
        out.toFile().deleteRecursively()
        Files.createDirectories(out)
        val works = findings.sortedBy { programs.getValue(it.program).tree.size }.distinctBy { it.program + it.outcome.kind }.groupBy { if (it.outcome.kind == Kind.DIFFERENT) it.program else it.outcome.kind.name + Builds.normal(it.outcome) }
            .values.flatMap { it.take(SAME) }.map { Work(it, programs.getValue(it.program), generators.getValue(it.program)) }
        for (some in works.chunked(TOGETHER)) {
            for (round in 1..ROUNDS) {
                val open = some.filter { !it.done }
                if (open.isEmpty()) break
                round(open)
                println("reduce, round $round: " + open.joinToString { "${it.finding.program} ${it.best.tree.size}" + if (it.done) " done" else "" })
            }
            for (w in some) {
                val o = outcome(w, compare(listOf(w.best), listOf(w.prod)).getValue(w.best.name))
                Files.writeString(out.resolve("${w.finding.program}-${w.finding.build}.kt"), w.best.text)
                Files.writeString(out.resolve("${w.finding.program}-${w.finding.build}.txt"), "${w.finding.outcome.kind.text}\n${o?.detail}\n--- jvm\n${o?.jvm}--- go\n${o?.go}")
            }
        }
        if (works.isNotEmpty()) println("reduce: the small programs are in $out")
    }

    /** The outcome among [of] that is the finding of [w]: the same kind, and the same message where there is one. */
    private fun outcome(w: Work, of: List<Outcome>): Outcome? =
        of.firstOrNull { it.prod == w.prod && it.kind == w.finding.outcome.kind && (it.kind == Kind.DIFFERENT || it.kind == Kind.HANG || Builds.normal(it) == Builds.normal(w.finding.outcome)) }

    private fun round(open: List<Work>) {
        val candidates = ArrayList<Candidate>()
        fun add(w: Work, tree: Node, edit: Edit?) { candidates += Candidate(w, Program("s0p%05d".format(candidates.size), tree), edit) }
        for (w in open) {
            // all steps of the last round together, and one half of them
            for (n in listOf(w.steps.size, w.steps.size / 2).filter { it > 1 }.distinct()) add(w, w.steps.take(n).fold(w.before) { t, e -> e.of(t) }, null)
            // then new steps: the big ones first, and some from the whole range, so that a small step that opens the way for others comes in time
            val declared = declared(w.best.tree.render())
            val now = text(w.best.tree) // an edit can write the tree as it is: a part that needs parentheses, put where the same part in parentheses is
            val all = w.best.tree.smaller(w.generator::literals).take(LOOK_AT).map { it to it.of(w.best.tree) }.filter { (_, t) -> text(t) !in w.tried && text(t) != now && resolves(t.render(), declared) }.distinctBy { (_, t) -> text(t) }.toList()
            val some = all.take(EACH / 2) + all.drop(EACH / 2).let { rest -> rest.filterIndexed { i, _ -> i % (rest.size / (EACH / 2) + 1) == 0 } }
            if (some.isEmpty()) w.done = true
            for ((edit, tree) in some) add(w, tree, edit)
        }
        if (candidates.isEmpty()) return
        val outcomes = candidates.groupBy { it.work.prod }.flatMap { (prod, of) -> compare(of.map { it.program }, listOf(prod)).entries }.associate { it.key to it.value }
        for ((w, of) in candidates.groupBy { it.work }) {
            val (good, bad) = of.partition { outcome(w, outcomes.getValue(it.program.name)) != null }
            for (c in bad) w.tried += text(c.program.tree)
            w.before = w.best.tree
            w.steps = good.mapNotNull { it.edit }
            // only a smaller program goes on: one of the same size with the finding, as some steps and sums of steps give, would be taken in turns for ever (P-843)
            val smallest = good.map { it.program }.minWithOrNull(SMALLEST)
            if (smallest != null && SMALLEST.compare(smallest, w.best) < 0) {
                w.best = smallest
                w.idle = 0
            } else w.idle++
            if (w.idle == PATIENCE) w.done = true
        }
    }

    private fun declared(text: String): Set<String> = DECLARED.findAll(text).flatMap { it.groupValues.drop(1) }.toSet() - ""

    /** Whether each name of [before] that [text] uses is still declared in it; saves kotlinc most of the programs that it would refuse. */
    private fun resolves(text: String, before: Set<String>): Boolean = (before - declared(text)).let { gone -> gone.isEmpty() || Regex("\\w+").findAll(text).none { it.value in gone } }

    private fun text(tree: Node) = digest(tree.render())

    private companion object {
        /** The names of declarations, then those of the parameters of lambdas and loops. */
        val DECLARED = Regex("\\b(?:val|var|fun|class|interface|object) (\\w+)|[({,] ?(\\w+)(?=(?:, \\(?\\w+\\)?)*\\)?(?: ->| in ))|\\{ \\(\\w+, (\\w+)\\) ->")

        /** The order of the programs of a reduction: fewer pieces, then less text. */
        val SMALLEST = compareBy<Program>({ it.tree.size }, { it.tree.render().length })

        /** Findings with the same message that are reduced, findings reduced at once, programs for each in one round, rounds, and rounds without a smaller program after which one ends. */
        const val SAME = 3
        const val TOGETHER = 16
        const val EACH = 24
        const val ROUNDS = 40
        const val PATIENCE = 3
        const val LOOK_AT = 1500
    }
}
