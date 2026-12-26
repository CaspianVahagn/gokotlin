package gokotlin.frontend

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import java.math.BigInteger

/** P-542: the digits of an integer literal as written, in Go's terms (`0xD8A25E`, `0b1010`, `1_000_000`), without its sign; null when they are the plain decimal number. Copies keep it. */
var IrConst.spelling: String? by irAttribute(copyByDefault = true)

/**
 * P-542 (PH-018): fir2ir keeps the value of a literal only, so a colour or a mask is a decimal number in the IR. The spelling comes from the literal's own syntax node, read off the FIR
 * before fir2ir, and goes onto the `IrConst` at the same offsets when it says the same number.
 */
internal object LiteralSpellings {
    /** The spellings of the literals of [files] by file and offsets. Never fails the build: whatever goes wrong leaves the numbers decimal. */
    fun read(files: List<FirFile>): Map<String, Map<Pair<Int, Int>, String>> = try {
        val out = HashMap<String, Map<Pair<Int, Int>, String>>()
        for (f in files) {
            val found = HashMap<Pair<Int, Int>, String>()
            f.accept(object : FirVisitorVoid() {
                override fun visitElement(element: FirElement) = element.acceptChildren(this)
                override fun visitLiteralExpression(literalExpression: FirLiteralExpression) {
                    val source = literalExpression.source ?: return
                    val token = SourceFormsCollector.numberToken(literalExpression) ?: return
                    val go = SourceFormsCollector.goLiteral(token.trimEnd('u', 'U', 'l', 'L')) ?: return
                    if (go.any { !it.isDigit() }) found[source.startOffset to source.endOffset] = go
                }
            })
            if (found.isNotEmpty()) f.sourceFile?.path?.let { out[it] = found }
        }
        out
    } catch (e: Exception) { emptyMap() } catch (e: LinkageError) { emptyMap() }

    fun mark(files: List<IrFile>, spellings: Map<String, Map<Pair<Int, Int>, String>>) {
        for (f in files) {
            val here = spellings[f.fileEntry.name] ?: continue
            f.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitConst(expression: IrConst) {
                    val text = here[expression.startOffset to expression.endOffset] ?: return
                    val number = expression.value as? Number ?: return
                    val written = SourceFormsCollector.goValue(text) ?: return
                    // the bits of an unsigned literal are the signed number of its width
                    val width = when (number) { is Byte -> 8; is Short -> 16; is Int -> 32; is Long -> 64; else -> return }
                    val value = BigInteger.valueOf(number.toLong())
                    if (written == value.abs() || value.signum() < 0 && written == value + BigInteger.ONE.shiftLeft(width)) expression.spelling = text
                }
            }, null)
        }
    }
}
