package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.name.Name

/**
 * P-810 (ADR-0070): a context parameter is an ordinary parameter in Go. fir2ir puts the contexts of a declaration, a call and a lambda in front of the extension receiver and of the other
 * parameters, so only the kind of the parameter changes and every later pass sees what `fun work(l: Log, n: Int)` gives it: in front of an extension receiver, and in the accessors of a
 * property, too. The origin [GoktOrigins.CONTEXT_PARAMETER] stays for the places that say something about it.
 *
 * A context without a name (`context(_: Log)`, every context of a lambda) has none in Go when nothing reads it (`_`). One that is handed on (to `work()`, or `contextOf<Log>()`) is named after its type,
 * by a name that nothing in the function has: the user's names stay as they are.
 */
class ContextParameterLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) = module.acceptVoid(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitFunction(declaration: IrFunction) {
            val contexts = declaration.parameters.filter { it.kind == IrParameterKind.Context }
            for (p in contexts) { p.kind = IrParameterKind.Regular; p.origin = GoktOrigins.CONTEXT_PARAMETER }
            val unnamed = contexts.filter { p -> p.name.asString().let { it == "_" || p.name.isSpecial || !it.all(Char::isJavaIdentifierPart) || it.startsWith("$") } }
            if (unnamed.isNotEmpty()) name(declaration, unnamed)
            // from the outside in: a lambda does not take the name of a context that it reads from around it
            super.visitFunction(declaration)
        }
    })

    private fun name(f: IrFunction, unnamed: List<IrValueParameter>) {
        val taken = HashSet<String>()
        val read = HashSet<IrValueSymbol>()
        f.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (element is IrValueDeclaration || element is IrSimpleFunction) { if (element !in unnamed) taken += element.name.asString() }
                element.acceptChildrenVoid(this)
            }
            override fun visitGetValue(expression: IrGetValue) { read += expression.symbol; taken += expression.symbol.owner.name.asString() }
            override fun visitCall(expression: IrCall) { taken += expression.symbol.owner.name.asString(); super.visitCall(expression) }
        })
        for (p in unnamed) {
            if (p.symbol !in read) { p.name = UNUSED; continue }
            val base = baseName(p)
            var n = base
            var i = 1
            while (!taken.add(n)) n = "${base}${++i}"
            p.name = Name.identifier(n)
        }
    }

    /** `log` of a `Log`, `httpClient` of an `HTTPClient`, `s` of a `String`: a type of Kotlin gives a letter, for its name is one of Go's or says too little. */
    private fun baseName(p: IrValueParameter): String {
        val fq = p.type.classFqName?.asString() ?: return "c"
        val name = fq.substringAfterLast('.').filter { it.isLetterOrDigit() || it == '_' }
        if (name.isEmpty() || !name[0].isLetter()) return "c"
        if (fq.startsWith("kotlin.")) return name[0].lowercase()
        val capitals = name.takeWhile { it.isUpperCase() }.length
        return if (capitals <= 1) name.replaceFirstChar { it.lowercaseChar() } else if (capitals == name.length) name.lowercase() else name.take(capitals - 1).lowercase() + name.drop(capitals - 1)
    }

    private companion object {
        /** The name of a parameter that a lambda leaves out (`{ _, y -> }`), printed as `_`. */
        val UNUSED: Name = Name.special("<unused var>")
    }
}
