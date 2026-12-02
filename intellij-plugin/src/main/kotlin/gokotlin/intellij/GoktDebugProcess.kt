package gokotlin.intellij

import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.ui.ConsoleView
import com.intellij.execution.ui.ExecutionConsole
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.fileTypes.PlainTextFileType
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiFileFactory
import com.intellij.ui.ColoredTextContainer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.xdebugger.XDebugProcess
import com.intellij.xdebugger.XDebugSession
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.breakpoints.XBreakpointHandler
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpoint
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProviderBase
import com.intellij.xdebugger.frame.XCompositeNode
import com.intellij.xdebugger.frame.XExecutionStack
import com.intellij.xdebugger.frame.XStackFrame
import com.intellij.xdebugger.frame.XSuspendContext
import com.intellij.xdebugger.frame.XValue
import com.intellij.xdebugger.frame.XValueChildrenList
import com.intellij.xdebugger.frame.XValueNode
import com.intellij.xdebugger.frame.XValuePlace
import java.util.concurrent.ConcurrentHashMap

/**
 * The debug process of a gokotlin program (S8-09, ADR-0012): the IDE side of a [DelveSession]. Breakpoints of [GoktLineBreakpointType] go to Delve as `<abs file>.kt:line`,
 * stops come back as `.kt` source positions, the variables of a frame are a plain tree of what Delve reports. Renderers, step filters, conditions: S8-11.
 */
class GoktDebugProcess(
    session: XDebugSession,
    client: DelveClient,
    private val handler: ProcessHandler,
    private val console: ExecutionConsole?,
) : XDebugProcess(session), DelveSession.Listener {
    private val delve = DelveSession(client, this)
    private val byDelveId = ConcurrentHashMap<Int, XLineBreakpoint<XBreakpointProperties<*>>>()
    private val delveIds = ConcurrentHashMap<XLineBreakpoint<XBreakpointProperties<*>>, Int>()

    private val breakpointHandler = object : XBreakpointHandler<XLineBreakpoint<XBreakpointProperties<*>>>(GoktLineBreakpointType::class.java) {
        override fun registerBreakpoint(breakpoint: XLineBreakpoint<XBreakpointProperties<*>>) {
            val file = breakpoint.sourcePosition?.file?.path ?: return
            delve.createBreakpoint(file, breakpoint.line + 1).whenComplete { id, error ->
                if (error != null) getSession().setBreakpointInvalid(breakpoint, (error.cause ?: error).message)
                else { byDelveId[id] = breakpoint; delveIds[breakpoint] = id; getSession().setBreakpointVerified(breakpoint) }
            }
        }

        override fun unregisterBreakpoint(breakpoint: XLineBreakpoint<XBreakpointProperties<*>>, temporary: Boolean) {
            val id = delveIds.remove(breakpoint) ?: return
            byDelveId.remove(id)
            delve.clearBreakpoint(id)
        }
    }

    override fun getBreakpointHandlers(): Array<XBreakpointHandler<*>> = arrayOf(breakpointHandler)

    override fun getEditorsProvider() = object : XDebuggerEditorsProviderBase() {
        override fun getFileType(): FileType = PlainTextFileType.INSTANCE
        override fun createExpressionCodeFragment(project: Project, text: String, context: PsiElement?, isPhysical: Boolean): PsiFile =
            PsiFileFactory.getInstance(project).createFileFromText("expression.txt", PlainTextFileType.INSTANCE, text)
    }

    override fun doGetProcessHandler(): ProcessHandler = handler

    override fun createConsole(): ExecutionConsole = console ?: super.createConsole()

    /** The breakpoints of the editor are registered by now: let the program (stopped at its entry by `gokt debug`) run. */
    override fun sessionInitialized() { delve.resume("continue") }

    override fun resume(context: XSuspendContext?) = delve.resume("continue")
    override fun startStepOver(context: XSuspendContext?) = delve.resume("next")
    override fun startStepInto(context: XSuspendContext?) = delve.resume("step")
    override fun startStepOut(context: XSuspendContext?) = delve.resume("stepOut")
    override fun startPausing() = delve.halt()

    override fun stop() {
        delve.stop()
        handler.destroyProcess()
    }

    override fun stopped(stop: DelveStop) {
        val context = GoktSuspendContext(stop)
        val breakpoint = stop.breakpointId?.let { byDelveId[it] }
        if (breakpoint != null) {
            if (!getSession().breakpointReached(breakpoint, null, context)) delve.resume("continue")
        } else getSession().positionReached(context)
    }

    override fun exited(stop: DelveStop) {
        // the process handler ends with gokt debug; the session ends with it
        ApplicationManager.getApplication().invokeLater { getSession().stop() }
    }

    override fun failed(e: Exception) {
        getSession().reportError("gokotlin: lost the connection to Delve: ${e.message}")
        getSession().stop()
    }

    private fun position(file: String?, line: Int): XSourcePosition? {
        val vf = file?.let { LocalFileSystem.getInstance().findFileByPath(it) } ?: return null
        return XDebuggerUtil.getInstance().createPosition(vf, line - 1)
    }

    private inner class GoktSuspendContext(private val stop: DelveStop) : XSuspendContext() {
        private val stack = GoktExecutionStack(stop)
        override fun getActiveExecutionStack(): XExecutionStack = stack
    }

    private inner class GoktExecutionStack(private val stop: DelveStop) : XExecutionStack("goroutine ${stop.goroutineId}", AllIcons.Debugger.ThreadCurrent) {
        private val top = GoktFrame(stop.goroutineId, DelveFrame(0, stop.file ?: "", stop.line, stop.function ?: "?"))
        override fun getTopFrame(): XStackFrame = top

        override fun computeStackFrames(firstFrameIndex: Int, container: XStackFrameContainer) {
            ApplicationManager.getApplication().executeOnPooledThread {
                try {
                    val frames = delve.stack(stop.goroutineId).drop(firstFrameIndex).map { GoktFrame(stop.goroutineId, it) }
                    container.addStackFrames(frames, true)
                } catch (e: Exception) { container.errorOccurred(e.message ?: "stack trace failed") }
            }
        }
    }

    private inner class GoktFrame(private val goroutine: Long, private val frame: DelveFrame) : XStackFrame() {
        override fun getSourcePosition(): XSourcePosition? = position(frame.file, frame.line)

        override fun customizePresentation(component: ColoredTextContainer) {
            component.append(frame.function.substringAfterLast('/'), SimpleTextAttributes.REGULAR_ATTRIBUTES)
            component.append("  ${frame.file.substringAfterLast('/')}:${frame.line}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
            component.setIcon(AllIcons.Debugger.Frame)
        }

        override fun computeChildren(node: XCompositeNode) {
            ApplicationManager.getApplication().executeOnPooledThread {
                try {
                    val list = XValueChildrenList()
                    delve.variables(goroutine, frame.index).forEach { list.add(it.name, GoktValue(it)) }
                    node.addChildren(list, true)
                } catch (e: Exception) { node.setErrorMessage(e.message ?: "locals failed") }
            }
        }
    }

    private class GoktValue(private val v: DelveVariable) : XValue() {
        override fun computePresentation(node: XValueNode, place: XValuePlace) {
            node.setPresentation(if (v.children.isEmpty()) AllIcons.Nodes.Variable else AllIcons.Debugger.Value, v.type, v.display, v.children.isNotEmpty())
        }

        override fun computeChildren(node: XCompositeNode) {
            val list = XValueChildrenList()
            v.children.forEachIndexed { i, c -> list.add(c.name.ifEmpty { "[$i]" }, GoktValue(c)) }
            node.addChildren(list, true)
        }
    }
}
