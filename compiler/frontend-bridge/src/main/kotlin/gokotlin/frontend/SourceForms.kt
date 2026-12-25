package gokotlin.frontend

import org.jetbrains.kotlin.KtLightSourceElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.com.intellij.lang.LighterASTNode
import org.jetbrains.kotlin.com.intellij.psi.TokenType
import org.jetbrains.kotlin.fir.backend.FirMetadataSource
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirEnumEntry
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.utils.isConst
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrMetadataSourceOwner
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.ConstantValueKind
import org.jetbrains.kotlin.util.getChildren
import java.math.BigInteger
import java.util.IdentityHashMap

/**
 * P-247: what the Go output keeps of the source that the IR does not hold: the KDoc of a declaration ([doc]) and the written form of the initializer of a `const val`
 * ([constForm]). Keys are the IR declarations of the user's files, as fir2ir made them (the lowerings keep them); no FIR type leaves the bridge.
 */
class SourceForms internal constructor(
    private val docs: IdentityHashMap<IrDeclaration, List<String>>,
    private val consts: IdentityHashMap<IrProperty, ConstForm>,
    private val comments: Map<String, List<BodyComment>> = emptyMap(),
) {
    /** P-547: the comments inside the function bodies of the file at [path], in source order. */
    fun comments(path: String): List<BodyComment> = comments[path].orEmpty()

    internal fun withComments(all: Map<String, List<BodyComment>>) = SourceForms(docs, consts, all)

    /** The KDoc of [d] as lines of text (no `/**`, `*/` and leading `*`; blank lines inside kept as empty lines), empty without one. */
    fun doc(d: IrDeclaration): List<String> = docs[d].orEmpty()

    /** The initializer of the `const val` [p] as written, when it is made of integer literals, operators and other constants only; null otherwise. */
    fun constForm(p: IrProperty): ConstForm? = consts[p]

    companion object {
        val NONE = SourceForms(IdentityHashMap(), IdentityHashMap())
    }
}

/**
 * The initializer of an integer `const val` as written (P-247), in Go's terms. Nothing here is checked against the value Kotlin gives the constant: the backend
 * evaluates the form as Go does and uses it only when that is the value of the constant (Kotlin's `Int` arithmetic wraps, Go's constant arithmetic does not).
 */
sealed interface ConstForm {
    /** An integer literal as Go writes it ([text]: `0x7f`, `0b1010`, `1_000_000`, the Kotlin `L` gone), and its value. */
    data class Literal(val text: String, val value: BigInteger) : ConstForm

    /** `-x`, `+x`, `^x` (Kotlin's `inv()`). */
    data class Unary(val op: String, val x: ConstForm) : ConstForm

    /** `l op r` with a Go operator: `+ - * / % & | ^ << >>`. */
    data class Binary(val op: String, val l: ConstForm, val r: ConstForm) : ConstForm

    /** A read of another integer `const val` of the program. */
    data class Ref(val property: IrProperty) : ConstForm
}

/** Builds the [SourceForms] of the user's files from their FIR (LightTree sources) and the IR that fir2ir made of it. */
@OptIn(DirectDeclarationsAccess::class)
internal object SourceFormsCollector {
    private val INTEGRAL = setOf(StandardClassIds.Int, StandardClassIds.Long, StandardClassIds.Short, StandardClassIds.Byte)
    private val UNARY = mapOf("unaryMinus" to "-", "unaryPlus" to "+", "inv" to "^")
    private val BINARY = mapOf(
        "plus" to "+", "minus" to "-", "times" to "*", "div" to "/", "rem" to "%",
        "and" to "&", "or" to "|", "xor" to "^", "shl" to "<<", "shr" to ">>",
    )

    /**
     * The forms of the integer `const val` initializers of [files], read before fir2ir (which leaves stubs where the FIR had initializers and bodies). Never fails the build:
     * whatever goes wrong leaves the constants folded.
     */
    fun constDrafts(files: List<FirFile>): Map<FirPropertySymbol, Draft> = try {
        val out = HashMap<FirPropertySymbol, Draft>()
        fun visit(d: FirDeclaration) {
            when (d) {
                is FirProperty -> if (d.isConst && d.returnTypeRef.coneType.classId in INTEGRAL) d.initializer?.let(::draft)?.let { out[d.symbol] = it }
                is FirRegularClass -> d.declarations.forEach(::visit)
                else -> {}
            }
        }
        for (f in files) f.declarations.forEach(::visit)
        out
    } catch (e: Exception) { emptyMap() } catch (e: LinkageError) { emptyMap() }

    /** The [SourceForms] of the user's files: KDoc from the FIR behind each IR declaration ([FirMetadataSource]), constants from [drafts]. Never fails the build. */
    fun collect(userFiles: List<IrFile>, drafts: Map<FirPropertySymbol, Draft>): SourceForms =
        try { build(userFiles, drafts) } catch (e: Exception) { SourceForms.NONE } catch (e: LinkageError) { SourceForms.NONE }

    private fun build(userFiles: List<IrFile>, drafts: Map<FirPropertySymbol, Draft>): SourceForms {
        val docs = IdentityHashMap<IrDeclaration, List<String>>()
        val firConsts = ArrayList<Pair<IrProperty, FirPropertySymbol>>()
        // the integer constants of the program by FIR symbol, for the references between them
        val bySymbol = HashMap<FirPropertySymbol, IrProperty>()
        fun visit(d: IrDeclaration) {
            if (d.origin != IrDeclarationOrigin.DEFINED) return
            val fir = ((d as? IrMetadataSourceOwner)?.metadata as? FirMetadataSource)?.fir
            when (d) {
                is IrClass -> {
                    fir?.let { f -> kdoc(f.source)?.let { docs[d] = it } }
                    val firEntries = (fir as? FirRegularClass)?.declarations?.filterIsInstance<FirEnumEntry>()?.associateBy { it.name }.orEmpty()
                    for (m in d.declarations) {
                        if (m is IrEnumEntry) firEntries[m.name]?.let { e -> kdoc(e.source)?.let { docs[m] = it } } else visit(m)
                    }
                }
                is IrFunction -> if ((d as? IrSimpleFunction)?.isFakeOverride != true) fir?.let { f -> kdoc(f.source)?.let { docs[d] = it } }
                is IrProperty -> if (!d.isFakeOverride) {
                    fir?.let { f -> kdoc(f.source)?.let { docs[d] = it } }
                    val p = fir as? FirProperty
                    if (p != null && d.isConst) { firConsts += d to p.symbol; bySymbol[p.symbol] = d }
                }
                else -> {}
            }
        }
        for (f in userFiles) for (d in f.declarations) visit(d)
        val consts = IdentityHashMap<IrProperty, ConstForm>()
        fun resolve(x: Draft): ConstForm? = when (x) {
            is Draft.Literal -> x.form
            is Draft.Unary -> resolve(x.x)?.let { ConstForm.Unary(x.op, it) }
            is Draft.Binary -> resolve(x.l)?.let { l -> resolve(x.r)?.let { r -> ConstForm.Binary(x.op, l, r) } }
            is Draft.Ref -> bySymbol[x.symbol]?.let(ConstForm::Ref)
        }
        for ((ir, symbol) in firConsts) drafts[symbol]?.let(::resolve)?.let { consts[ir] = it }
        return SourceForms(docs, consts)
    }

    /** A [ConstForm] whose references are still FIR symbols. */
    internal sealed interface Draft {
        class Literal(val form: ConstForm) : Draft
        class Unary(val op: String, val x: Draft) : Draft
        class Binary(val op: String, val l: Draft, val r: Draft) : Draft
        class Ref(val symbol: FirPropertySymbol) : Draft
    }

    // ------------------------------------------------------------ KDoc

    /** The KDoc of the declaration whose syntax node is [source] (the parser makes a preceding KDoc a child of the declaration), as lines. */
    private fun kdoc(source: KtSourceElement?): List<String>? {
        val s = source as? KtLightSourceElement ?: return null
        // a property of the primary constructor has the parameter as its source, with the KDoc written on the parameter
        if (s.kind !is KtRealSourceElementKind && s.kind != KtFakeSourceElementKind.PropertyFromParameter) return null
        val tree = s.treeStructure
        val node = s.lighterASTNode.getChildren(tree).firstOrNull { it.tokenType == KtTokens.DOC_COMMENT } ?: return null
        return kdocLines(tree.toString(node).toString()).takeIf { it.isNotEmpty() }
    }

    /** `/** A. \n * B. */` -> `A.`, `B.`: the delimiters and each line's leading `*` (and one space after it) removed, blank lines at either end dropped. */
    internal fun kdocLines(text: String): List<String> {
        val body = text.removePrefix("/**").removeSuffix("*/")
        val lines = body.split('\n').map { raw ->
            val l = raw.trimEnd().trimStart()
            val rest = if (l.startsWith("*")) l.substring(1) else l
            if (rest.startsWith(" ")) rest.substring(1) else rest
        }
        return lines.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }.map { it.trimEnd() }
    }

    // ------------------------------------------------------------ constants

    private fun draft(e: FirExpression): Draft? = when (e) {
        is FirLiteralExpression -> literal(e)?.let(Draft::Literal)
        is FirFunctionCall -> {
            val sym = e.calleeReference.toResolvedCallableSymbol()
            val owner = sym?.callableId?.classId
            val receiver = e.explicitReceiver
            if (sym == null || owner !in INTEGRAL || receiver == null) null
            else {
                val name = sym.name.asString()
                val args = e.argumentList.arguments
                val x = draft(receiver)
                when {
                    x == null -> null
                    args.isEmpty() -> UNARY[name]?.let { Draft.Unary(it, x) }
                    args.size == 1 -> BINARY[name]?.let { op -> draft(args[0])?.let { Draft.Binary(op, x, it) } }
                    else -> null
                }
            }
        }
        is FirPropertyAccessExpression -> (e.calleeReference.toResolvedCallableSymbol() as? FirPropertySymbol)?.takeIf { it.isConst }?.let(Draft::Ref)
        else -> null
    }

    private fun literal(e: FirLiteralExpression): ConstForm? {
        val value = when (e.kind) {
            ConstantValueKind.Int, ConstantValueKind.Long, ConstantValueKind.Byte, ConstantValueKind.Short, ConstantValueKind.IntegerLiteral -> (e.value as? Number)?.toLong()
            else -> null
        }?.let(BigInteger::valueOf) ?: return null
        val magnitude = value.abs()
        val written = numberToken(e)?.let(::goLiteral)?.takeIf { goValue(it) == magnitude } ?: magnitude.toString()
        val lit = ConstForm.Literal(written, magnitude)
        return if (value.signum() < 0) ConstForm.Unary("-", lit) else lit
    }

    /** The integer token of the literal [e] as written, without a sign; null for any other literal. */
    internal fun numberToken(e: FirLiteralExpression): String? {
        val s = e.source as? KtLightSourceElement
        val node = s?.lighterASTNode
        val tree = s?.treeStructure
        // `-0x10` is one literal of the frontend: the sign is the prefix expression around the number
        val number: LighterASTNode? = when (node?.tokenType) {
            KtNodeTypes.INTEGER_CONSTANT -> node
            KtNodeTypes.PREFIX_EXPRESSION -> node.getChildren(tree!!).let { kids ->
                val op = kids.firstOrNull { it.tokenType == KtNodeTypes.OPERATION_REFERENCE }
                val operand = kids.filter { it.tokenType != KtNodeTypes.OPERATION_REFERENCE && it.tokenType != TokenType.WHITE_SPACE && it.tokenType !in KtTokens.COMMENTS }
                if (op != null && tree.toString(op).toString() == "-" && operand.singleOrNull()?.tokenType == KtNodeTypes.INTEGER_CONSTANT) operand.single() else null
            }
            else -> null
        }
        return number?.let { tree!!.toString(it).toString() }
    }

    /** The Kotlin integer literal [text] (one token) as Go writes it: without the `L` suffix and with one `_` where Kotlin allows several; null for an unsigned literal. */
    internal fun goLiteral(text: String): String? {
        if (text.isEmpty() || text.last() == 'u' || text.last() == 'U' || text.endsWith("uL") || text.endsWith("UL")) return null
        val t = text.removeSuffix("L").removeSuffix("l")
        val out = StringBuilder()
        for (c in t) if (c != '_' || out.lastOrNull() != '_') out.append(c)
        return out.toString()
    }

    /** The value Go gives the integer literal [t] (`0x`, `0b`, `0o` and a leading `0` for octal, `_` between digits); null when Go would not accept it. */
    internal fun goValue(t: String): BigInteger? {
        val (radix, digits) = when {
            t.startsWith("0x") || t.startsWith("0X") -> 16 to t.substring(2)
            t.startsWith("0b") || t.startsWith("0B") -> 2 to t.substring(2)
            t.startsWith("0o") || t.startsWith("0O") -> 8 to t.substring(2)
            t.length > 1 && t[0] == '0' -> 8 to t.substring(1)
            else -> 10 to t
        }
        if (digits.isEmpty() || digits.endsWith("_") || "__" in digits || (radix == 10 && digits.startsWith("_"))) return null
        val clean = digits.replace("_", "")
        if (clean.isEmpty() || clean.any { Character.digit(it, radix) < 0 }) return null
        return BigInteger(clean, radix)
    }
}
