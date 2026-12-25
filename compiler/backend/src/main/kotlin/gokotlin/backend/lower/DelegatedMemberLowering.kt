package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrDeclarationBase
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-584: the members that fir2ir generates for `class Twice(r: Reader) : Reader by r` carry the annotations of the members they override, with the `@GoName` of the binding stub
 * (or of a Kotlin interface). They are overrides like any the program writes, which have no Go name of their own: the annotation is taken off.
 */
class DelegatedMemberLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration.origin == IrDeclarationOrigin.DELEGATED_MEMBER) plain(declaration)
                super.visitSimpleFunction(declaration)
            }
            override fun visitProperty(declaration: IrProperty) {
                if (declaration.origin == IrDeclarationOrigin.DELEGATED_MEMBER) plain(declaration)
                super.visitProperty(declaration)
            }
        }, null)
    }

    private fun plain(d: IrDeclarationBase) {
        val name = GoStub.annotation(d) ?: return
        d.annotations = d.annotations.filter { it !== name }
    }
}
