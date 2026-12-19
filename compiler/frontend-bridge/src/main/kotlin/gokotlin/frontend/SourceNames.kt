package gokotlin.frontend

import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.com.intellij.lang.LighterASTNode
import org.jetbrains.kotlin.com.intellij.psi.TokenType
import org.jetbrains.kotlin.com.intellij.psi.tree.TokenSet
import org.jetbrains.kotlin.com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.parsing.KotlinLightParser
import org.jetbrains.kotlin.util.getChildren

/**
 * What the tools before the analysis need to know of one Kotlin source, read from its LightTree, the syntax tree the frontend parses the file into, without resolution:
 * the binder (P-200) runs before the analysis, which needs the stubs of the Go packages these names select, and the project layout (P-205) decides the program, the Kotlin
 * packages and the dependency boundary before anything is compiled. Before P-200 / P-205 these were regexes over the source lines, which missed every form formatted
 * otherwise (a trailing comment, a `;`, backticked names, a directive over several lines, modifiers) and counted names in comments and strings.
 *
 * - [packageName]: the name of the package directive, backticks removed (`""`: the default package).
 * - [declaresMain]: the file declares a top-level `fun main(...)`: a function named `main` without receiver and type parameters, with any modifiers and parameters.
 * - [imports]: the path of each import directive whose first name is a root (`import go.crypto.`md5`.sum`, `import go.os.*`, `import go.fmt.println as p`), as the
 *   frontend reads it: the names with backticks removed, without `.*` (see [Name.allUnder]) and alias ([Name.alias]); its position is the directive's.
 * - [qualified]: each fully qualified name in an expression or a type that starts with a root: the chain of `.name` selectors on a receiver-less root (`go.path.filepath
 *   .base("a")` is `go.path.filepath.base`; a call ends the chain with its callee, a safe call, index, operator or callable reference before it), and the names of a user
 *   type (`go.net.http.Request`; a name with type arguments ends it); its position is the root's. Names in comments and string literals are not names of the program.
 * - [declared]: the simple names of the top-level declarations (functions, properties, classes, interfaces, objects, type aliases; extensions by their own name) that
 *   are not `private` or `internal`, backticks removed, in source order. P-397: a library build matches the unresolved name of a library's error against the declarations of the other libraries' sources.
 * - [fileAnnotations]: the `@file:` annotations (also the entries of `@file:[A B]`) with their type as written and their arguments.
 *
 * Names hold at least two names, in source order (duplicates kept). Positions are 1-based lines and columns (in characters).
 */
class SourceNames private constructor(
    val packageName: String,
    val declaresMain: Boolean,
    val imports: List<Name>,
    val qualified: List<Name>,
    val fileAnnotations: List<FileAnnotation>,
    val declared: List<String> = emptyList(),
) {
    /** A dotted name: [names] without backticks; for an import its [alias] and whether it ends in `.*` ([allUnder]). */
    class Name(val names: List<String>, val line: Int, val column: Int, val alias: String? = null, val allUnder: Boolean = false) {
        override fun toString(): String = names.joinToString(".")
    }

    /** A file annotation: its [type] as written (`GoBlankImport`, `gokotlin.GoBlankImport`), its [arguments] in order, the position of the entry. */
    class FileAnnotation(val type: List<String>, val arguments: List<Argument>, val line: Int, val column: Int)

    /** An argument of an annotation: its [name] when named (`path = ...`), its [string] value when it is a string literal without templates (escapes decoded), else null. */
    class Argument(val name: String?, val string: String?)

    companion object {
        /** The roots of the names: Go packages (`go.<path>`) and the gokotlin library (`gokotlin.<name>`: the extensions of [ExtSources], `gokotlin.GoBlankImport`). */
        val ROOTS: Set<String> = setOf("go", "gokotlin")

        /** What [text] (one `.kt` file) holds; names start with one of [roots]. A text that does not parse yields what the parts that do hold. */
        fun of(text: CharSequence, roots: Set<String> = ROOTS): SourceNames {
            check(Pipeline.parserReady) // the parser builder is a service of the IntelliJ application
            val tree = KotlinLightParser.buildLightTree(text, null, null)
            return Scan(text, tree, roots).run()
        }

        /** Whitespace, comments and the dot between the parts of a qualified expression. */
        private val SKIP = TokenSet.orSet(KtTokens.COMMENTS, TokenSet.create(TokenType.WHITE_SPACE, KtTokens.DOT, TokenType.ERROR_ELEMENT))
    }

    private class Scan(val text: CharSequence, val tree: FlyweightCapableTreeStructure<LighterASTNode>, val roots: Set<String>) {
        val imports = ArrayList<Name>()
        val qualified = ArrayList<Name>()
        val annotations = ArrayList<FileAnnotation>()
        var packageName = ""
        var declaresMain = false
        val declared = ArrayList<String>()

        /** The offsets at which the lines of [text] start, for [line] and [column]. */
        private val lineStarts: IntArray = run {
            val starts = arrayListOf(0)
            for (i in text.indices) if (text[i] == '\n') starts += i + 1
            starts.toIntArray()
        }

        /** A pre-order walk in source order, without recursion (a long chain or a deep expression is as deep as the tree). */
        fun run(): SourceNames {
            val root = tree.root
            for (c in children(root)) {
                when (c.tokenType) {
                    KtNodeTypes.PACKAGE_DIRECTIVE -> packageName = children(c).firstOrNull { it.tokenType == KtNodeTypes.REFERENCE_EXPRESSION || it.tokenType == KtNodeTypes.DOT_QUALIFIED_EXPRESSION }
                        ?.let { pathOf(it).joinToString(".") }.orEmpty()
                    KtNodeTypes.FUN -> { if (isMain(c)) declaresMain = true; declaredName(c) }
                    KtNodeTypes.PROPERTY, KtNodeTypes.CLASS, KtNodeTypes.OBJECT_DECLARATION, KtNodeTypes.TYPEALIAS -> declaredName(c)
                    KtNodeTypes.FILE_ANNOTATION_LIST -> fileAnnotations(c)
                }
            }
            // a node with `inner`: the receiver of a qualified expression or the qualifier of a user type, whose name is part of the outer one
            val stack = ArrayDeque<Pair<LighterASTNode, Boolean>>()
            stack.addLast(root to false)
            while (stack.isNotEmpty()) {
                val (node, inner) = stack.removeLast()
                when (node.tokenType) {
                    KtNodeTypes.IMPORT_DIRECTIVE -> { importName(node)?.let { imports += it }; continue }
                    KtNodeTypes.PACKAGE_DIRECTIVE -> continue
                    KtNodeTypes.DOT_QUALIFIED_EXPRESSION -> if (!inner) expressionName(node)?.let { qualified += it }
                    KtNodeTypes.USER_TYPE -> if (!inner) typeName(node)?.let { qualified += it }
                }
                val children = children(node)
                val receiver = if (node.tokenType == KtNodeTypes.DOT_QUALIFIED_EXPRESSION) parts(node).firstOrNull() else null
                for (c in children.asReversed()) {
                    val isInner = c === receiver || (node.tokenType == KtNodeTypes.USER_TYPE && c.tokenType == KtNodeTypes.USER_TYPE)
                    stack.addLast(c to isInner)
                }
            }
            return SourceNames(packageName, declaresMain, imports, qualified, annotations, declared)
        }

        /** The name of a top-level declaration: its own identifier (a receiver or a type is a node of its own, not an identifier child); not of a `private` or `internal` one (no other module sees it). */
        private fun declaredName(d: LighterASTNode) {
            val hidden = children(d).firstOrNull { it.tokenType == KtNodeTypes.MODIFIER_LIST }?.let { m -> children(m).any { it.tokenType == KtTokens.PRIVATE_KEYWORD || it.tokenType == KtTokens.INTERNAL_KEYWORD } } ?: false
            if (!hidden) children(d).firstOrNull { it.tokenType == KtTokens.IDENTIFIER }?.let { declared += textOf(it).removeSurrounding("`") }
        }

        /** A top-level function named `main` (backticks removed) with a parameter list, no receiver type before the name and no type parameters. */
        private fun isMain(fn: LighterASTNode): Boolean {
            val c = children(fn)
            val nameAt = c.indexOfFirst { it.tokenType == KtTokens.IDENTIFIER }
            if (nameAt < 0 || textOf(c[nameAt]).removeSurrounding("`") != "main") return false
            if (c.take(nameAt).any { it.tokenType == KtNodeTypes.TYPE_REFERENCE }) return false // `fun String.main()`
            if (c.any { it.tokenType == KtNodeTypes.TYPE_PARAMETER_LIST }) return false
            return c.any { it.tokenType == KtNodeTypes.VALUE_PARAMETER_LIST }
        }

        /** The entries of a file annotation list: `@file:A(...)` and the ones of `@file:[A(...) B]`. */
        private fun fileAnnotations(list: LighterASTNode) {
            for (c in children(list)) {
                when (c.tokenType) {
                    KtNodeTypes.ANNOTATION_ENTRY -> annotationEntry(c)?.let { annotations += it }
                    KtNodeTypes.ANNOTATION -> children(c).filter { it.tokenType == KtNodeTypes.ANNOTATION_ENTRY }.forEach { e -> annotationEntry(e)?.let { annotations += it } }
                }
            }
        }

        private fun annotationEntry(entry: LighterASTNode): FileAnnotation? {
            val c = children(entry)
            val type = c.firstOrNull { it.tokenType == KtNodeTypes.CONSTRUCTOR_CALLEE }?.let { callee ->
                children(callee).firstOrNull { it.tokenType == KtNodeTypes.TYPE_REFERENCE }?.let { ref -> children(ref).firstOrNull { it.tokenType == KtNodeTypes.USER_TYPE } }
            }?.let { userTypeNames(it).map { (name, _) -> name } } ?: return null
            if (type.isEmpty()) return null
            val arguments = c.firstOrNull { it.tokenType == KtNodeTypes.VALUE_ARGUMENT_LIST }?.let { list ->
                children(list).filter { it.tokenType == KtNodeTypes.VALUE_ARGUMENT }.map { argument(it) }
            }.orEmpty()
            return FileAnnotation(type, arguments, line(entry.startOffset), column(entry.startOffset))
        }

        private fun argument(arg: LighterASTNode): Argument {
            val c = children(arg)
            val name = c.firstOrNull { it.tokenType == KtNodeTypes.VALUE_ARGUMENT_NAME }
                ?.let { n -> children(n).firstOrNull { it.tokenType == KtNodeTypes.REFERENCE_EXPRESSION } }?.let { name(it) }
            if (c.any { it.tokenType == KtTokens.MUL }) return Argument(name, null) // a spread
            val value = c.lastOrNull { it.tokenType == KtNodeTypes.STRING_TEMPLATE }?.takeIf { it === c.lastOrNull { n -> n.tokenType !in SKIP } }
            return Argument(name, value?.let { stringValue(it) })
        }

        /** The value of a string literal (plain or raw) whose entries are text and escapes only; null when it has a template entry. */
        private fun stringValue(template: LighterASTNode): String? {
            val out = StringBuilder()
            for (e in children(template)) {
                when (e.tokenType) {
                    KtTokens.OPEN_QUOTE, KtTokens.CLOSING_QUOTE -> {}
                    KtNodeTypes.LITERAL_STRING_TEMPLATE_ENTRY -> out.append(textOf(e))
                    KtNodeTypes.ESCAPE_STRING_TEMPLATE_ENTRY -> out.append(unescape(textOf(e)) ?: return null)
                    else -> return null
                }
            }
            return out.toString()
        }

        /** A Kotlin escape sequence (`\t`, `é`, ...) as its character, null for one the lexer would not accept. */
        private fun unescape(s: String): String? = when {
            s.length == 2 && s[0] == '\\' -> when (s[1]) {
                't' -> "\t"; 'b' -> "\b"; 'n' -> "\n"; 'r' -> "\r"; '\'' -> "'"; '"' -> "\""; '\\' -> "\\"; '$' -> "$"
                else -> null
            }
            s.length == 6 && s.startsWith("\\u") -> s.substring(2).toIntOrNull(16)?.toChar()?.toString()
            else -> null
        }

        /** An import directive whose path starts with a root, read as the frontend's `convertImportDirective` reads it: the names of its reference or qualified expression. */
        private fun importName(directive: LighterASTNode): Name? {
            val c = children(directive)
            val path = c.firstOrNull { it.tokenType == KtNodeTypes.REFERENCE_EXPRESSION || it.tokenType == KtNodeTypes.DOT_QUALIFIED_EXPRESSION } ?: return null
            val names = pathOf(path)
            if (names.size < 2 || names[0] !in roots) return null
            val alias = c.firstOrNull { it.tokenType == KtNodeTypes.IMPORT_ALIAS }?.let { a -> children(a).firstOrNull { it.tokenType == KtTokens.IDENTIFIER } }?.let { name(it) }
            return Name(names, line(directive.startOffset), column(directive.startOffset), alias, c.any { it.tokenType == KtTokens.MUL })
        }

        /** The names of a reference or a qualified expression of references (a package or import path). */
        private fun pathOf(path: LighterASTNode): List<String> {
            val names = ArrayList<String>()
            val stack = ArrayDeque<LighterASTNode>().apply { addLast(path) }
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                when (n.tokenType) {
                    KtNodeTypes.REFERENCE_EXPRESSION -> names += name(n)
                    KtNodeTypes.DOT_QUALIFIED_EXPRESSION -> children(n).asReversed().forEach { stack.addLast(it) }
                }
            }
            return names
        }

        /** The name of a qualified expression that is no receiver of another one: `root.a.b`, ending at the first call (with its callee) or any other selector. */
        private fun expressionName(outer: LighterASTNode): Name? {
            val selectors = ArrayList<LighterASTNode>()
            var cur = outer
            while (cur.tokenType == KtNodeTypes.DOT_QUALIFIED_EXPRESSION) {
                val p = parts(cur)
                if (p.size != 2) return null
                selectors += p[1]
                cur = p[0]
            }
            if (cur.tokenType != KtNodeTypes.REFERENCE_EXPRESSION) return null
            val names = arrayListOf(name(cur))
            if (names[0] !in roots) return null
            for (s in selectors.asReversed()) {
                when (s.tokenType) {
                    KtNodeTypes.REFERENCE_EXPRESSION -> names += name(s)
                    KtNodeTypes.CALL_EXPRESSION -> {
                        parts(s).firstOrNull()?.takeIf { it.tokenType == KtNodeTypes.REFERENCE_EXPRESSION }?.let { names += name(it) }
                        break
                    }
                    else -> break
                }
            }
            return if (names.size >= 2) Name(names, line(cur.startOffset), column(cur.startOffset)) else null
        }

        /** The names of a user type that is no qualifier of another one, from its innermost qualifier out, ending at a name with type arguments. */
        private fun typeName(outer: LighterASTNode): Name? {
            val parts = userTypeNames(outer)
            val names = ArrayList<String>()
            for ((name, typeArguments) in parts) { names += name; if (typeArguments) break }
            if (names.size < 2 || names[0] !in roots) return null
            val first = innermost(outer)
            return Name(names, line(first.startOffset), column(first.startOffset))
        }

        /** The names of a user type from its innermost qualifier out, each with whether it has type arguments; up to the first level without a name. */
        private fun userTypeNames(outer: LighterASTNode): List<Pair<String, Boolean>> {
            val levels = ArrayList<LighterASTNode>()
            var cur: LighterASTNode? = outer
            while (cur != null) {
                levels += cur
                cur = children(cur).firstOrNull { it.tokenType == KtNodeTypes.USER_TYPE }
            }
            val out = ArrayList<Pair<String, Boolean>>()
            for (t in levels.asReversed()) {
                val c = children(t)
                val ref = c.firstOrNull { it.tokenType == KtNodeTypes.REFERENCE_EXPRESSION } ?: break
                out += name(ref) to c.any { it.tokenType == KtNodeTypes.TYPE_ARGUMENT_LIST }
            }
            return out
        }

        private fun innermost(type: LighterASTNode): LighterASTNode {
            var cur = type
            while (true) cur = children(cur).firstOrNull { it.tokenType == KtNodeTypes.USER_TYPE } ?: return cur
        }

        private fun children(n: LighterASTNode): List<LighterASTNode> = n.getChildren(tree)

        private fun parts(n: LighterASTNode): List<LighterASTNode> = children(n).filter { it.tokenType !in SKIP }

        private fun textOf(n: LighterASTNode): String = text.subSequence(n.startOffset, n.endOffset).toString()

        /** The name of a reference expression or an identifier, backticks removed. */
        private fun name(ref: LighterASTNode): String = textOf(ref).removeSurrounding("`")

        /** The 1-based line of [offset]. */
        private fun line(offset: Int): Int {
            val i = lineStarts.binarySearch(offset)
            return (if (i >= 0) i else -i - 2) + 1
        }

        /** The 1-based column of [offset] in its line. */
        private fun column(offset: Int): Int = offset - lineStarts[line(offset) - 1] + 1
    }
}
