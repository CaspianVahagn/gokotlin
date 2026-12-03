package gokotlin.intellij

/**
 * Frame names and frame filtering of the debugger (S8-11, ADR-0027). Free of IDE types, so the rules are tested on synthetic frames.
 *
 * The naming rule is the one of `rt/throwable.go` `kotlinFunction` (S4-06): a Go function of package `main` is a Kotlin frame, the suffix `.func1` / `.func1.2` of a function
 * literal is cut (a try body, a lambda: shown as the enclosing function), everything else (the Go runtime, `rt`, the Go library) is not the program's.
 */
object GoktFrames {
    /** The Go package of the generated code (the program's own functions, `main.Guarded`). */
    private const val PROGRAM = "main."
    private val CLOSURE_SUFFIX = Regex("""(\.func\d+(\.\d+)*)+$""")

    /** The Go function of a frame without its closure suffix; null for a frame that is not the program's. */
    fun kotlinFunction(goFunction: String): String? =
        if (goFunction.startsWith(PROGRAM)) CLOSURE_SUFFIX.replace(goFunction, "") else null

    fun isClosure(goFunction: String): Boolean = goFunction.startsWith(PROGRAM) && CLOSURE_SUFFIX.containsMatchIn(goFunction)

    /** The `rt` functions that start a coroutine body or a flow: `rt.RunBlocking`, `(*rt.Scope).Launch`, `rt.Async`, `rt.CoroutineScope`, `rt.WithTimeout`, `rt.NewFlow`, `rt.Produce` ... */
    private val COROUTINE_BUILDER = Regex("""^rt\.(\(\*Scope\)\.Launch|RunBlocking\w*|RunMain|Async\w*|CoroutineScope\w*|SupervisorScope\w*|WithTimeout\w*|WithContext\w*|NewFlow|Produce\w*)$""")
    private val TYPE_ARGUMENTS = Regex("""\[[^\]]*]""")

    /**
     * Is [goFunction] (a Delve name such as `github.com/x/gokotlin/rt.(*Scope).Launch` or `.../rt.Async[go.shape.int]`) an rt builder that only runs the user's coroutine
     * body (ADR-0029 section 10)? Stepping into it is stepping into the body, so the builder is glue.
     */
    fun isCoroutineBuilder(goFunction: String): Boolean =
        COROUTINE_BUILDER.matches(CLOSURE_SUFFIX.replace(TYPE_ARGUMENTS.replace(goFunction.substringAfterLast('/'), ""), ""))

    /** A frame of the program: a `.kt` source file (the `//line` directives of a debug build hold absolute paths). */
    fun isUserFile(file: String): Boolean = file.endsWith(".kt")

    /**
     * The name the frames view shows for the Go function [goFunction] (`main.Guarded.func1` is `guarded`, `main.(*Counter).Add` is `Counter.add`,
     * `main.(*ShapeBase).Describe` is `Shape.describe`, `main.NewSquare` is `Square.<init>`). Go capitalises every public name (D22): the first letter of a function is
     * lower-cased again, the Kotlin convention (a Kotlin function named in upper case is shown lower case, the one inexactness of this reverse mapping).
     * A frame that is not the program's keeps its Go name.
     */
    fun displayName(goFunction: String): String {
        val name = kotlinFunction(goFunction) ?: return goFunction.substringAfterLast('/')
        val rest = name.removePrefix(PROGRAM)
        val method = Regex("""^\(\*?(\w+)\)\.(\w+)$""").matchEntire(rest)
        if (method != null) return "${method.groupValues[1].removeSuffix("Base").let(::classCase)}.${functionCase(method.groupValues[2])}"
        constructorOf(rest)?.let { return "$it.<init>" }
        return functionCase(rest)
    }

    private val CONSTRUCTOR = Regex("""^(?:New|new|init)([A-Z]\w*?)(?:Base)?(?:_\d+)?$""")

    /** `NewSquare`, `newSquare`, `initShape`: the class a generated constructor function belongs to; null for any other function. */
    fun constructorOf(rest: String): String? = CONSTRUCTOR.matchEntire(rest)?.groupValues?.get(1)

    private fun classCase(s: String) = s.replaceFirstChar { it.uppercaseChar() }
    private fun functionCase(s: String) = s.replaceFirstChar { it.lowercaseChar() }

    /** Is the goroutine at a constructor glue function (`NewSquare`, `initShape`, ADR-0002)? */
    fun isConstructorFunction(goFunction: String): Boolean = kotlinFunction(goFunction)?.removePrefix(PROGRAM)?.let { it.none { c -> c == '.' } && constructorOf(it) != null } == true

    /**
     * The frames the frames view shows. Frames that are not `.kt` (the Go runtime, `rt`, the library) are collapsed away; a function literal frame (a try body, a
     * lambda) stands for its enclosing function, so a directly following frame of that very function is the same Kotlin frame and is dropped. [showAll] keeps everything
     * (the "show library frames" setting).
     */
    fun userFrames(frames: List<DelveFrame>, showAll: Boolean = false): List<DelveFrame> {
        if (showAll) return frames
        val result = ArrayList<DelveFrame>()
        for (f in frames) {
            if (!isUserFile(f.file)) continue
            val last = result.lastOrNull()
            if (last != null && isClosure(last.function) && kotlinFunction(last.function) == kotlinFunction(f.function) && !isClosure(f.function)) continue
            result += f
        }
        return result
    }

    /** Where inside [frames] the Kotlin frame of a panicking `throw` is: the first user frame under the outermost `runtime.gopanic` (the original throw, not a re-panic of a catch). */
    fun throwSite(frames: List<DelveFrame>): DelveFrame? {
        val outermost = frames.indexOfLast { it.function == "runtime.gopanic" }
        return frames.drop(if (outermost < 0) 0 else outermost + 1).firstOrNull { isUserFile(it.file) }
    }
}

/** What kind of line a `.kt` stop is on, answered by the source text (the plugin reads the document; tests pass a map). */
enum class LineKind {
    CODE, DECLARATION, TRY, CLASS_HEADER,
    /** code of an `init { }` block or of a member property initializer: the part of a constructor that is the user's */
    INIT_CODE,
}

/** The `fun f(...) {` / `try {` / `class C(...) : B {` line texts that the generated wrappers are mapped to. */
object LineKinds {
    private val FUN = Regex("""^((public|private|internal|protected|open|override|abstract|final|inline|suspend|operator|infix|tailrec|external)\s+)*fun\b.*\{\s*(//.*)?$""")
    private val CLASS = Regex("""^((public|private|internal|protected|open|abstract|final|sealed|data|enum|inner|value|annotation)\s+)*(class|object|interface)\b.*""")

    fun of(text: String): LineKind {
        val t = text.trim()
        return when {
            t.startsWith("try {") || t == "try" || t.startsWith("try{") -> LineKind.TRY
            FUN.matches(t) -> LineKind.DECLARATION
            CLASS.matches(t) -> LineKind.CLASS_HEADER
            else -> LineKind.CODE
        }
    }
}

/** What to do after the target stopped for a Step Into / Over / Out. */
sealed class StepVerdict {
    /** The stop is a place the user wants to see. */
    object Accept : StepVerdict()
    /** Issue [command] (`step`, `next`, `stepOut`, `continue`) and review the next stop in the same way. */
    class Issue(val command: String) : StepVerdict() { override fun toString() = "Issue($command)" }
}

/**
 * The step filter (S8-11, ADR-0027): Step Into / Over / Out stay in user code. [review] is asked after each stop of a stepping command and either accepts it or issues a
 * further command, as the Kotlin/JVM debugger does with its step filters ("step into a library method is a step over").
 *
 * [intent] is the command the user gave (`step`, `next`, `stepOut`), [start] the place it was given at, [stack] the frames of the new stop, innermost first (all of them,
 * including the runtime's), [returnedFromLibrary] whether the previous verdict of this command was a step out of library code, [lineKind] the kind of a `.kt` line.
 */
class StepFilter(private val lineKind: (file: String, line: Int) -> LineKind) {
    fun review(intent: String, start: DelveFrame?, stack: List<DelveFrame>, returnedFromLibrary: Boolean = false): StepVerdict {
        if (stack.isEmpty()) return StepVerdict.Accept
        val top = stack.first()
        val users = stack.filter { GoktFrames.isUserFile(it.file) }

        // 1. not the program's code (rt, the Go library, the runtime): into it is over it, out of main into the runtime is the end of the program
        if (!GoktFrames.isUserFile(top.file)) {
            // a Step Into on `launch { }` / `runBlocking { }` lands in the rt builder: it is glue, go on in it until the body of the coroutine is entered (or the builder returns)
            if (intent == "step" && GoktFrames.isCoroutineBuilder(top.function)) return StepVerdict.Issue("step")
            return when {
                users.isEmpty() -> StepVerdict.Issue("continue")
                else -> StepVerdict.Issue("stepOut")
            }
        }
        val topLogical = GoktFrames.kotlinFunction(top.function)
        val startLogical = start?.let { GoktFrames.kotlinFunction(it.function) }

        // 2. the closure of a try (entry, exit, its deferred handler): its nearest user caller is at the same line
        if (GoktFrames.isClosure(top.function)) {
            val caller = users.getOrNull(1)
            if (caller != null && caller.file == top.file && caller.line == top.line) return StepVerdict.Issue(intent)
        }
        // 2b. a step into a library function that was stepped out of again is back in the middle of the line it began on: go on from there
        if (returnedFromLibrary && start != null && top.function == start.function && top.file == start.file && top.line == start.line && intent != "stepOut") return StepVerdict.Issue(intent)
        // 3. step out of a function literal leaves the Kotlin function, not the literal
        if (intent == "stepOut" && topLogical != null && topLogical == startLogical) return StepVerdict.Issue("stepOut")
        // 4. back in the function from its closure (or into the closure from it) on the line the command began on: the same statement seen twice
        if (start != null && topLogical != null && topLogical == startLogical && top.function != start.function && top.file == start.file && top.line == start.line) {
            return StepVerdict.Issue(intent)
        }
        // 4b. another statement of the line the command began on, in the same frame (`for { }` of an inlined runCatching, a second call on the line): Step Over and Into go by lines
        if (intent != "stepOut" && start != null && start.depth > 0 && stack.size == start.depth && top.function == start.function && top.file == start.file && top.line == start.line) {
            return StepVerdict.Issue(intent)
        }
        // 5. generated glue: the line of a `fun` header (the prologue), of `try {`, of a class header; the constructor functions (`NewSquare`, `initShape`: the `initBase` chain, ADR-0002)
        //    are skipped but for the user's `init` blocks and property initialisers
        if (intent != "stepOut") {
            val kind = lineKind(top.file, top.line)
            if (GoktFrames.isConstructorFunction(top.function) && kind != LineKind.INIT_CODE) return StepVerdict.Issue(intent)
            val sameSpot = start != null && start.function == top.function && start.line == top.line && start.file == top.file
            if (!sameSpot && (kind == LineKind.TRY || kind == LineKind.DECLARATION)) return StepVerdict.Issue(intent)
        }
        return StepVerdict.Accept
    }
}
