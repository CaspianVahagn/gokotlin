package gokotlin.frontend

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirConstructor
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid

/**
 * S3-14: a `value class` with other than one constructor parameter (a multi-field value class) has no representation for fir2ir, which throws
 * "Value class has no representation" as an internal error. Such a class is reported here, with its position, before fir2ir runs: an unsupported
 * construct (a diagnostic, not a crash). The single-property classes pass (they are the Go named types of the backend).
 */
internal object ValueClassGuard {
    @OptIn(DirectDeclarationsAccess::class)
    fun run(files: List<FirFile>): List<ConstProblem> {
        val problems = ArrayList<ConstProblem>()
        for (file in files) file.accept(object : FirVisitorVoid() {
            override fun visitElement(element: FirElement) {
                element.acceptChildren(this)
            }

            override fun visitRegularClass(regularClass: FirRegularClass) {
                if (regularClass.status.isValue) {
                    val params = regularClass.declarations.filterIsInstance<FirConstructor>().firstOrNull { it.isPrimary }?.valueParameters?.size ?: 0
                    if (params != 1) {
                        problems += ConstProblem(file.sourceFile, regularClass.source?.startOffset ?: 0,
                            "unsupported: value class ${regularClass.name.asString()} with other than one property (S3-14: a multi-field value class is not supported)")
                    }
                }
                visitElement(regularClass)
            }
        })
        return problems
    }
}
