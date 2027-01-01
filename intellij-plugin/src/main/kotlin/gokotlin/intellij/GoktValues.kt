package gokotlin.intellij

/** What the variables view shows for one Delve variable (S8-11): a Kotlin-looking summary and the children that are worth opening. */
class Rendered(val text: String, val children: List<Child> = emptyList()) {
    class Child(val name: String, val value: DelveVariable)
}

/**
 * The renderers of the gokotlin value representations (S8-11, ADR-0027), on Delve's variable trees, free of IDE types. Delve loads the values with a depth limit
 * (`MaxVariableRecurse`): a pointer whose target is not loaded has no children and is shown by its address.
 *
 * | Go | shown as |
 * |---|---|
 * | `*int`, `*string` ... (a nullable box, plan D13) | the value, `null` for a nil pointer |
 * | `*T`, `T` (class, data class) | `Point(x=1, y=2)`, the fields with Kotlin names; the `XBase` parents of an open class are flattened, `self` is hidden |
 * | an interface value (an open class) | the dynamic value: the subclass fields are there |
 * | `*rt.Lazy[T]` | the value, or `not initialized` |
 * | `*rt.Pair`, `*rt.Triple` | `(a, b)` |
 * | `*rt.Result[T]` | `Success(v)` / `Failure(e)` |
 * | `[]T`, `*[]T` (`MutableList`, ADR-0004) | `[1, 2, 3]`, the elements as children |
 * | `map[K]V` | `{k=v}` |
 * | an enum (`ColorGreen (1)`) | the entry |
 * | an `rt.Throwable` | `IllegalStateException: message` (+ cause) |
 */
object GoktValues {
    private val PRIMITIVES = setOf(
        "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "uintptr", "float32", "float64", "bool", "string", "rune", "byte",
    )
    private val HIDDEN_FIELDS = setOf("self", "mu", "unsynchronized")
    private val TEMPORARY = Regex("_t[0-9]+_*|~r\\d+|~b\\d+|&?_")

    /** Locals and parameters that the frame view does not list: the compiler temporaries `_t<n>` and Delve's return slots. */
    fun isHidden(name: String): Boolean = TEMPORARY.matches(name)

    /** The Kotlin name of a Go field or variable: `Side` is `side`, `name_` is `name`, an escaped keyword `type_` is `type`. */
    fun kotlinName(goName: String): String = goName.trimEnd('_').ifEmpty { goName }.let { if (it.length > 1 && it[1].isUpperCase()) it else it.replaceFirstChar { c -> c.lowercaseChar() } }

    /** The simple Kotlin class name of a Go type: `*main.Square` is `Square`, `*github.com/x/rt.IllegalStateExceptionBase` is `IllegalStateException`. */
    fun className(goType: String): String = goType.trimStart('*').substringAfterLast('/').substringAfterLast('.').substringBefore('[').removeSuffix("Base")

    private fun isPackageOf(goType: String, pkg: String): Boolean = goType.trimStart('*').let { it.startsWith("$pkg.") || it.contains("/$pkg.") }

    private fun isRt(goType: String, name: String) = goType.trimStart('*').let { it.substringAfterLast('/').startsWith("rt.$name[") || it.substringAfterLast('/') == "rt.$name" }

    /** Is the type a primitive of the Go mapping (a pointer to it is a nullable box)? */
    fun isPrimitive(goType: String): Boolean = goType in PRIMITIVES

    private val KOTLIN_PRIMITIVES = mapOf(
        "int" to "Int", "int8" to "Byte", "int16" to "Short", "int32" to "Int", "int64" to "Long", "float32" to "Float", "float64" to "Double", "bool" to "Boolean",
        "string" to "String", "rune" to "Char", "uint8" to "UByte", "uint16" to "UShort", "uint32" to "UInt", "uint64" to "ULong",
    )

    /** The Kotlin type shown in the "type" column: `*int` is `Int?`, `[]int` is `List<Int>`, `*main.Counter` is `Counter`. Go types without a Kotlin counterpart keep their name. */
    fun kotlinType(goType: String): String = when {
        goType in KOTLIN_PRIMITIVES -> KOTLIN_PRIMITIVES.getValue(goType)
        goType.startsWith("*") && goType.drop(1) in KOTLIN_PRIMITIVES -> KOTLIN_PRIMITIVES.getValue(goType.drop(1)) + "?"
        goType.startsWith("*[]") -> "MutableList<" + kotlinType(goType.drop(3)) + ">"
        goType.startsWith("[]") -> "List<" + kotlinType(goType.drop(2)) + ">"
        goType.startsWith("map[") -> "Map<" + goType.substring(4, goType.indexOf(']')).let(::kotlinType) + ", " + kotlinType(goType.substring(goType.indexOf(']') + 1)) + ">"
        goType.startsWith("*") || goType.contains('.') -> className(goType).let { n -> if (goType.contains("[")) n + "<" + goType.substringAfter('[').removeSuffix("]").split(',').joinToString(", ") { kotlinType(it) } + ">" else n }
        else -> goType
    }

    fun isNilPointer(v: DelveVariable): Boolean = v.type.startsWith("*") && (v.value == "0" || v.value == "0x0")

    /** The synthetic `ctx context.Context` that every suspend function and coroutine lambda takes first (ADR-0029, P-27): the user never wrote it. */
    fun isCoroutineContext(v: DelveVariable): Boolean = v.name == "ctx" && v.type.substringAfterLast('/') == "context.Context"

    /** The receiver of a coroutine lambda, `launch { }` / `runBlocking { }`: a parameter `this`, `_this1`, `_this2` ... of type `*rt.Scope` (or `*rt.ProducerScope`) is the Kotlin `this`. */
    private fun isScopeReceiver(v: DelveVariable): Boolean = Regex("_?this\\d*").matches(v.name) && (isRt(v.type.removePrefix("*"), "Scope") || isRt(v.type.removePrefix("*"), "ProducerScope"))

    /** The names the frame's variables are shown with: the receiver (the first argument of a method) is `this`; `ctx` of a suspend frame is hidden, the scope of a coroutine lambda is `this`. */
    fun frameVariables(goFunction: String, args: List<DelveVariable>, locals: List<DelveVariable>): List<Pair<String, DelveVariable>> {
        val isMethod = GoktFrames.kotlinFunction(goFunction)?.removePrefix("main.")?.startsWith("(") == true
        val result = ArrayList<Pair<String, DelveVariable>>()
        args.forEachIndexed { i, a ->
            if (isHidden(a.name) || isCoroutineContext(a)) return@forEachIndexed
            result += (if ((i == 0 && isMethod) || isScopeReceiver(a)) "this" else kotlinName(a.name)) to a
        }
        locals.forEach { if (!isHidden(it.name)) result += kotlinName(it.name) to it }
        return result
    }

    fun render(v: DelveVariable): Rendered {
        if (v.unreadable.isNotEmpty()) return Rendered("<unreadable: ${v.unreadable}>")
        val type = v.type
        return when {
            type == "void" -> Rendered("null")
            type.startsWith("*") -> pointer(v)
            isInterface(v) -> iface(v)
            type.startsWith("[]") -> slice(v)
            type.startsWith("map[") -> map(v)
            type == "string" -> Rendered("\"${v.value}\"")
            isEnum(v) -> Rendered(enumEntry(v))
            v.children.isNotEmpty() -> struct(v)
            else -> Rendered(v.value.ifEmpty { type })
        }
    }

    private fun isInterface(v: DelveVariable) = v.children.size == 1 && (v.children[0].name == "data" || v.children[0].type == "void") && v.value.isEmpty()

    private fun iface(v: DelveVariable): Rendered = render(v.children[0])

    private val ENUM_VALUE = Regex("""^(\w+) \((-?\d+)\)$""")

    private fun isEnum(v: DelveVariable) = v.type.startsWith("main.") && v.children.isEmpty() && ENUM_VALUE.matches(v.value)

    /** The Go constant name and ordinal of an enum value (`ColorGreen (1)` of `main.Color` is `Green`, 1): the Kotlin entry name is in the generated `colorNames` table. */
    fun enumParts(v: DelveVariable): Pair<String, Int>? {
        val m = ENUM_VALUE.matchEntire(v.value) ?: return null
        val typeName = className(v.type)
        return m.groupValues[1].removePrefix(typeName) to m.groupValues[2].toInt()
    }

    private fun enumEntry(v: DelveVariable): String = enumParts(v)?.let { (entry, ordinal) -> "${className(v.type)}.${entry.ifEmpty { "#$ordinal" }.uppercase()}" } ?: v.value

    private fun pointer(v: DelveVariable): Rendered {
        if (isNilPointer(v)) return Rendered("null")
        val target = v.children.firstOrNull() ?: return Rendered(v.value)
        val elem = v.type.removePrefix("*")
        return when {
            isPrimitive(elem) -> render(target)
            isRt(elem, "Lazy") -> lazy(target)
            isRt(elem, "Pair") || isRt(elem, "Triple") -> tuple(target)
            isRt(elem, "Result") -> result(target)
            else -> render(target)
        }
    }

    private fun field(v: DelveVariable, name: String) = v.children.firstOrNull { it.name == name }

    private fun lazy(v: DelveVariable): Rendered {
        val done = field(v, "done")?.value.let { it == "1" || it == "true" } // `true`: rt before 0.22.6
        val value = field(v, "value")
        return if (done && value != null) render(value) else Rendered("not initialized")
    }

    private fun tuple(v: DelveVariable): Rendered {
        val parts = v.children.filter { it.name in setOf("First", "Second", "Third") }
        return Rendered("(" + parts.joinToString(", ") { brief(it) } + ")", parts.map { Rendered.Child(kotlinName(it.name), it) })
    }

    private fun result(v: DelveVariable): Rendered {
        val err = field(v, "err")
        val failed = err != null && render(err).text != "null"
        return if (failed) Rendered("Failure(${brief(err!!)})", listOf(Rendered.Child("exception", err)))
        else field(v, "value")?.let { Rendered("Success(${brief(it)})", listOf(Rendered.Child("value", it))) } ?: Rendered("Result")
    }

    private fun slice(v: DelveVariable): Rendered {
        val shown = v.children.take(8).joinToString(", ") { brief(it) }
        val more = if (v.length > 8) ", ... (${v.length} elements)" else ""
        return Rendered("[$shown$more]", v.children.mapIndexed { i, c -> Rendered.Child("$i", c) })
    }

    private fun map(v: DelveVariable): Rendered {
        val entries = v.children.chunked(2).filter { it.size == 2 }
        val shown = entries.take(6).joinToString(", ") { "${brief(it[0])}=${brief(it[1])}" }
        return Rendered("{$shown${if (entries.size > 6) ", ..." else ""}}", entries.map { Rendered.Child(brief(it[0]), it[1]) })
    }

    /** A one-line text of a value for the summaries: no children. */
    fun brief(v: DelveVariable): String = render(v).text

    /** The fields of a struct with the embedded `XBase` parents flattened (base fields first) and the lowering internals dropped. */
    fun fields(v: DelveVariable): List<Rendered.Child> {
        val out = ArrayList<Rendered.Child>()
        for (c in v.children) {
            when {
                c.name in HIDDEN_FIELDS -> {}
                c.name.endsWith("Base") && c.type.endsWith("Base") -> out += fields(c)
                else -> out += Rendered.Child(kotlinName(c.name), c)
            }
        }
        return out
    }

    /** Is the struct an exception: does the `ThrowableBase` of rt sit in its embedding chain? */
    fun isThrowable(v: DelveVariable): Boolean = v.children.any { (it.name == "ThrowableBase" && it.type.endsWith("rt.ThrowableBase")) || (it.name.endsWith("Base") && isThrowable(it)) }

    private fun throwableBase(v: DelveVariable): DelveVariable? =
        v.children.firstNotNullOfOrNull { if (it.name == "ThrowableBase") it else if (it.name.endsWith("Base")) throwableBase(it) else null }

    private fun struct(v: DelveVariable): Rendered {
        val name = className(v.type)
        if (isThrowable(v)) return throwable(v, name)
        val fields = fields(v)
        val text = if (isPackageOf(v.type, "main") && fields.isNotEmpty() && fields.size <= 4) "$name(" + fields.joinToString(", ") { "${it.name}=${brief(it.value)}" } + ")" else name
        return Rendered(text, fields)
    }

    private fun throwable(v: DelveVariable, name: String): Rendered {
        val base = throwableBase(v)
        val message = base?.let { field(it, "message") }
        val cause = base?.let { field(it, "cause") }
        val text = StringBuilder(name)
        val messageText = message?.takeIf { !isNilPointer(it) }?.let { render(it).text.trim('"') }
        if (messageText != null) text.append(": ").append(messageText)
        val children = ArrayList<Rendered.Child>()
        if (message != null) children += Rendered.Child("message", message)
        val causeRendered = cause?.let { render(it).text }
        if (cause != null && causeRendered != "null") { children += Rendered.Child("cause", cause); text.append(" (caused by ").append(causeRendered).append(")") }
        return Rendered(text.toString(), children)
    }
}
