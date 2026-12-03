package gokotlin.intellij

import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.ui.ConsoleViewContentType
import com.intellij.execution.ui.ExecutionConsole
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.ui.ColoredTextContainer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.xdebugger.XDebugProcess
import com.intellij.xdebugger.XDebugSession
import com.intellij.xdebugger.XDebuggerManager
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.XExpression
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.breakpoints.XBreakpoint
import com.intellij.xdebugger.breakpoints.XBreakpointHandler
import com.intellij.xdebugger.breakpoints.XBreakpointListener
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpoint
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator
import com.intellij.xdebugger.frame.XCompositeNode
import com.intellij.xdebugger.frame.XExecutionStack
import com.intellij.xdebugger.frame.XStackFrame
import com.intellij.xdebugger.frame.XSuspendContext
import com.intellij.xdebugger.frame.XValue
import com.intellij.xdebugger.frame.XValueChildrenList
import com.intellij.xdebugger.frame.XValueNode
import com.intellij.xdebugger.frame.XValuePlace
import com.intellij.xdebugger.stepping.XSmartStepIntoHandler
import com.intellij.xdebugger.stepping.XSmartStepIntoVariant
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtFile
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/**
 * The debug process of a gokotlin program (S8-09, ADR-0012; S8-11, ADR-0027): the IDE side of a [DelveSession].
 *
 * Breakpoints: [GoktLineBreakpointType] (line, lambda, method, with Go-syntax condition, hit count and log expression) and [GoktExceptionBreakpointType] go to Delve,
 * also while the program runs; a breakpoint Delve refuses is marked invalid with the reason ([BreakpointValidation]). Stops are reviewed ([review]): the step filter keeps
 * Step Into / Over / Out in `.kt` code ([StepFilter]), a line breakpoint of the wrong scope or an exception of the wrong class is let through. The frames view shows the Kotlin
 * frames with Kotlin names ([GoktFrames]), the variables view the renderers of [GoktValues], the evaluator takes Go syntax.
 */
class GoktDebugProcess(
    session: XDebugSession,
    client: DelveClient,
    private val handler: ProcessHandler,
    private val console: ExecutionConsole?,
) : XDebugProcess(session), DelveSession.Listener, DelveSession.Reviewer {
    private val delve = DelveSession(client, this).also { it.reviewer = this }
    private val disposable = Disposer.newDisposable("gokotlin-debug")

    private val byDelveId = ConcurrentHashMap<Int, XBreakpoint<*>>()
    private val delveIds = ConcurrentHashMap<XBreakpoint<*>, List<Int>>()
    /** Delve ids of the exception breakpoints that are `rt.Uncaught` ones (the others are `_panic.start` ones) */
    private val uncaughtIds = ConcurrentHashMap.newKeySet<Int>()
    private val temporaryIds = ConcurrentHashMap.newKeySet<Int>()
    private val dedupe = GoktExceptions.Dedupe()
    private val stopReview = GoktStopReview(delve)
    @Volatile private var smartTarget: String? = null

    private val stepFilter = StepFilter(::lineKindOf)

    private val lineHandler = object : XBreakpointHandler<XLineBreakpoint<GoktBreakpointProperties>>(GoktLineBreakpointType::class.java) {
        override fun registerBreakpoint(breakpoint: XLineBreakpoint<GoktBreakpointProperties>) = registerLine(breakpoint)
        override fun unregisterBreakpoint(breakpoint: XLineBreakpoint<GoktBreakpointProperties>, temporary: Boolean) = unregister(breakpoint)
    }

    private val exceptionHandler = object : XBreakpointHandler<XBreakpoint<GoktExceptionProperties>>(GoktExceptionBreakpointType::class.java) {
        override fun registerBreakpoint(breakpoint: XBreakpoint<GoktExceptionProperties>) = registerException(breakpoint)
        override fun unregisterBreakpoint(breakpoint: XBreakpoint<GoktExceptionProperties>, temporary: Boolean) = unregister(breakpoint)
    }

    init {
        // a condition, hit count, enabled flag or class filter changed in the dialog: Delve has the old one, so register again
        val manager = XDebuggerManager.getInstance(session.project).breakpointManager
        val util = XDebuggerUtil.getInstance()
        manager.addBreakpointListener(util.findBreakpointType(GoktLineBreakpointType::class.java), object : XBreakpointListener<XLineBreakpoint<GoktBreakpointProperties>> {
            override fun breakpointChanged(breakpoint: XLineBreakpoint<GoktBreakpointProperties>) = reregister(breakpoint) { registerLine(breakpoint) }
        }, disposable)
        manager.addBreakpointListener(util.findBreakpointType(GoktExceptionBreakpointType::class.java), object : XBreakpointListener<XBreakpoint<GoktExceptionProperties>> {
            override fun breakpointChanged(breakpoint: XBreakpoint<GoktExceptionProperties>) = reregister(breakpoint) { registerException(breakpoint) }
        }, disposable)
    }

    // ---- breakpoints -------------------------------------------------------------------------------------------------------------------------------------

    private val signatures = ConcurrentHashMap<XBreakpoint<*>, String>()

    /** What of a breakpoint Delve knows: a change of anything else (the log expression, the suspend policy) needs no new registration. */
    private fun signature(breakpoint: XBreakpoint<*>): String = listOf(
        breakpoint.isEnabled, breakpoint.conditionExpression?.expression, (breakpoint as? XLineBreakpoint<*>)?.line,
        when (val p = breakpoint.properties) {
            is GoktBreakpointProperties -> p.state.let { "${it.scope}|${it.hitCount}|${it.function}|${it.classes}" }
            is GoktExceptionProperties -> p.state.let { "${it.exceptionClass}|${it.caught}|${it.uncaught}" }
            else -> ""
        },
    ).joinToString("\u0000")

    /** The condition, hit count, scope or enabled flag of a registered breakpoint changed: Delve has the old one, so register it again. */
    private fun reregister(breakpoint: XBreakpoint<*>, register: () -> Unit) {
        if (signatures[breakpoint] == signature(breakpoint)) return
        unregister(breakpoint)
        register()
    }

    private fun remember(breakpoint: XBreakpoint<*>, ids: List<Int>) {
        delveIds[breakpoint] = ids
        ids.forEach { byDelveId[it] = breakpoint }
    }

    private fun unregister(breakpoint: XBreakpoint<*>) {
        signatures.remove(breakpoint)
        val ids = delveIds.remove(breakpoint) ?: return
        ids.forEach { byDelveId.remove(it); uncaughtIds.remove(it); delve.clearBreakpoint(it) }
    }

    private fun invalid(breakpoint: XBreakpoint<*>, reason: String?) {
        if (breakpoint is XLineBreakpoint<*>) session.setBreakpointInvalid(breakpoint, reason)
        else session.reportMessage("gokotlin exception breakpoint: $reason", com.intellij.openapi.ui.MessageType.WARNING)
    }

    private fun verified(breakpoint: XBreakpoint<*>) { if (breakpoint is XLineBreakpoint<*>) verified(breakpoint) }

    private fun registerLine(breakpoint: XLineBreakpoint<GoktBreakpointProperties>) {
        signatures[breakpoint] = signature(breakpoint)
        if (!breakpoint.isEnabled) return
        val file = breakpoint.sourcePosition?.file ?: return
        val props = breakpoint.properties ?: GoktBreakpointProperties()
        val line = breakpoint.line
        val shape = ReadAction.compute<LineShape, RuntimeException> {
            FileDocumentManager.getInstance().getDocument(file)?.let { GoktPsi.shape(session.project, it, line) } ?: LineShape(false, null, null, null, false)
        }
        if (shape.insideInlineFunction) return invalid(breakpoint, BreakpointValidation.INLINED)
        val hit = try { GoktNames.hitCondition(props.hitCount) } catch (e: IllegalArgumentException) { return invalid(breakpoint, e.message) }
        val condition = breakpoint.conditionExpression?.expression?.takeIf { it.isNotBlank() }?.let { GoktNames.translateExpression(it, shape.enclosingClass?.let(GoktNames::receiverOf)) }

        if (props.scope == BreakpointScope.METHOD && props.function.isNotEmpty()) {
            val pattern = GoktNames.functionPattern(props.function, props.classes)
            delve.listFunctions(pattern).thenCompose { names ->
                if (names.isEmpty()) CompletableFuture.failedFuture(DelveException("No Go function matches the Kotlin function ${props.function} ($pattern)"))
                else names.map { delve.createBreakpoint(BreakpointRequest(functionName = it, condition = condition, hitCondition = hit)) }.let { futures ->
                    CompletableFuture.allOf(*futures.toTypedArray()).thenApply { futures.map { f -> f.join() } }
                }
            }.whenComplete { ids, error ->
                if (error != null) invalid(breakpoint, (error.cause ?: error).message) else { remember(breakpoint, ids); verified(breakpoint) }
            }
            return
        }
        val path = file.path
        delve.createBreakpoint(BreakpointRequest(file = path, line = line + 1, condition = condition, hitCondition = hit)).whenComplete { id, error ->
            if (error == null) { remember(breakpoint, listOf(id)); verified(breakpoint); return@whenComplete }
            val message = (error.cause ?: error).message.orEmpty()
            if (BreakpointValidation.isNoStatement(message)) {
                // not set: tell the user why, and where the next line with code is
                delve.edit { nextMappedLine(path, line + 1) }.whenComplete { next, _ -> invalid(breakpoint, BreakpointValidation.reason(message, line + 1, next)) }
            } else invalid(breakpoint, BreakpointValidation.reason(message, line + 1, null))
        }
    }

    /** The first line after [line] (up to eight lines on) that takes a breakpoint; the probe is removed again. Runs while the target is stopped. */
    private fun nextMappedLine(path: String, line: Int): Int? {
        for (candidate in line + 1..line + 8) {
            try {
                val id = delve.client.call("RPCServer.CreateBreakpoint", com.google.gson.JsonObject().apply { add("Breakpoint", BreakpointRequest(file = path, line = candidate).toJson()) })["Breakpoint"].asJsonObject["id"].asInt
                delve.client.call("RPCServer.ClearBreakpoint", com.google.gson.JsonObject().apply { addProperty("Id", id) })
                return candidate
            } catch (_: Exception) {}
        }
        return null
    }

    private fun registerException(breakpoint: XBreakpoint<GoktExceptionProperties>) {
        signatures[breakpoint] = signature(breakpoint)
        if (!breakpoint.isEnabled) return
        val p = breakpoint.properties
        if (!p.caught && !p.uncaught) return
        // "uncaught only" stops in rt.Uncaught, everything else at the throw: Delve cannot tell at the throw whether a catch will take the exception (ADR-0027)
        val uncaughtOnly = p.uncaught && !p.caught
        val request = if (uncaughtOnly) BreakpointRequest(functionName = GoktExceptions.UNCAUGHT_FUNCTION, condition = GoktExceptions.UNCAUGHT_CONDITION)
        else BreakpointRequest(functionName = GoktExceptions.THROWN_FUNCTION, condition = GoktExceptions.THROWN_CONDITION)
        delve.createBreakpoint(request).whenComplete { id, error ->
            if (error != null) invalid(breakpoint, "Delve could not stop at ${request.functionName}: ${(error.cause ?: error).message}")
            else { if (uncaughtOnly) uncaughtIds += id; remember(breakpoint, listOf(id)); verified(breakpoint) }
        }
    }

    override fun getBreakpointHandlers(): Array<XBreakpointHandler<*>> = arrayOf(lineHandler, exceptionHandler)

    override fun getEditorsProvider(): XDebuggerEditorsProvider = GoktEditorsProvider

    override fun doGetProcessHandler(): ProcessHandler = handler

    override fun createConsole(): ExecutionConsole = console ?: super.createConsole()

    // ---- running and stepping ----------------------------------------------------------------------------------------------------------------------------

    /** The breakpoints of the editor are registered by now: let the program (stopped at its entry by `gokt debug`) run. */
    override fun sessionInitialized() { delve.resume("continue") }

    override fun resume(context: XSuspendContext?) = delve.resume("continue")
    override fun startStepOver(context: XSuspendContext?) = delve.resume("next")
    override fun startStepInto(context: XSuspendContext?) = delve.resume("step")
    override fun startStepOut(context: XSuspendContext?) = delve.resume("stepOut")
    override fun startPausing() = delve.halt()

    /** Run to Cursor: a breakpoint of its own at the line, removed at the next stop. */
    override fun runToPosition(position: XSourcePosition, context: XSuspendContext?) {
        delve.createBreakpoint(BreakpointRequest(file = position.file.path, line = position.line + 1)).whenComplete { id, error ->
            if (id != null) temporaryIds += id else session.reportMessage("gokotlin: cannot run to the cursor: ${(error.cause ?: error).message}", com.intellij.openapi.ui.MessageType.WARNING)
            delve.resume("continue")
        }
    }

    // Smart Step Into: the calls of the line, in source order; the chosen one is stepped to through the step filter
    override fun getSmartStepIntoHandler(): XSmartStepIntoHandler<*> = object : XSmartStepIntoHandler<CallVariant>() {
        override fun computeSmartStepVariants(position: XSourcePosition): List<CallVariant> = ReadAction.compute<List<CallVariant>, RuntimeException> {
            val psi = PsiManager.getInstance(session.project).findFile(position.file) as? KtFile ?: return@compute emptyList()
            val document = FileDocumentManager.getInstance().getDocument(position.file) ?: return@compute emptyList()
            if (position.line >= document.lineCount) return@compute emptyList()
            val range = com.intellij.openapi.util.TextRange(document.getLineStartOffset(position.line), document.getLineEndOffset(position.line))
            PsiTreeUtil.findChildrenOfType(psi, KtCallExpression::class.java).filter { range.contains(it.textRange.startOffset) && it.calleeExpression != null }
                .sortedBy { it.textRange.startOffset }.map { CallVariant(it.calleeExpression!!.text, range) }
        }
        override fun getPopupTitle(position: XSourcePosition): String = "Step into which call?"
        override fun startStepInto(variant: CallVariant, context: XSuspendContext?) {
            smartTarget = variant.name
            delve.resume("step")
        }
    }

    private class CallVariant(val name: String, private val range: com.intellij.openapi.util.TextRange) : XSmartStepIntoVariant() {
        override fun getText(): String = "$name()"
        override fun getHighlightRange(): com.intellij.openapi.util.TextRange = range
    }

    override fun stop() {
        Disposer.dispose(disposable)
        delve.stop()
        handler.destroyProcess()
    }

    // ---- review of a stop (before the IDE hears of it) ---------------------------------------------------------------------------------------------------

    override fun review(stop: DelveStop, intent: String, start: DelveFrame?, returnedFromLibrary: Boolean): String? {
        val id = stop.breakpointId
        if (id != null) {
            if (id < 0) return null
            val breakpoint = byDelveId[id] ?: return if (id in temporaryIds) null else "continue"
            @Suppress("UNCHECKED_CAST")
            return when (breakpoint.properties) {
                is GoktBreakpointProperties -> reviewLine(stop, breakpoint as XLineBreakpoint<GoktBreakpointProperties>)?.let { passOver(intent) }
                is GoktExceptionProperties -> reviewException(stop, breakpoint as XBreakpoint<GoktExceptionProperties>, id)?.let { passOver(intent) }
                else -> null
            }
        }
        if (intent == "step" || intent == "next" || intent == "stepOut") {
            if (GoktSettings.getInstance().showLibraryFrames) return null
            val stack = try { delve.stack(stop.goroutineId, 256) } catch (e: Exception) { return null }
            smartTarget?.let { target ->
                val top = stack.firstOrNull()
                val matches = top != null && GoktFrames.isUserFile(top.file) && GoktFrames.kotlinFunction(top.function)?.removePrefix("main.")?.let { it.substringAfterLast('.').equals(target, ignoreCase = true) } == true
                val leftTheLine = start != null && top != null && top.function == start.function && top.line != start.line
                if (matches || leftTheLine) smartTarget = null
                else return if (top != null && top.function == start?.function) "step" else "stepOut"
            }
            return when (val verdict = stepFilter.review(intent, start, stack, returnedFromLibrary)) {
                is StepVerdict.Accept -> null
                is StepVerdict.Issue -> verdict.command
            }
        }
        return null
    }

    /** A breakpoint stop that is let through goes on with what the user was doing: a step goes on stepping, anything else continues. */
    private fun passOver(intent: String): String = if (intent == "step" || intent == "next" || intent == "stepOut") intent else "continue"

    private fun reviewLine(stop: DelveStop, breakpoint: XLineBreakpoint<GoktBreakpointProperties>): String? =
        if (stopReview.acceptLineHit(stop, breakpoint.properties?.scope ?: BreakpointScope.ANY)) null else "continue"

    private fun reviewException(stop: DelveStop, breakpoint: XBreakpoint<GoktExceptionProperties>, id: Int): String? {
        val uncaught = id in uncaughtIds
        val value = try { delve.eval(stop.goroutineId, 0, if (uncaught) GoktExceptions.UNCAUGHT_VALUE else GoktExceptions.THROWN_VALUE, recurse = 12) } catch (e: Exception) { return null }
        if (!GoktExceptions.matches(breakpoint.properties.exceptionClass, GoktExceptions.chain(value))) return "continue"
        if (!uncaught && !dedupe.first(stop.goroutineId, GoktExceptions.objectAddress(value))) return "continue"
        return null
    }

    // ---- stops --------------------------------------------------------------------------------------------------------------------------------------------

    override fun stopped(stop: DelveStop) {
        smartTarget = null
        temporaryIds.toList().forEach { temporaryIds -= it; delve.clearBreakpoint(it) }
        val breakpoint = stop.breakpointId?.let { byDelveId[it] }
        val frames = try { delve.stack(stop.goroutineId) } catch (e: Exception) { emptyList() }
        val exception = breakpoint?.properties is GoktExceptionProperties
        val context = GoktSuspendContext(stop, frames, if (exception) GoktFrames.throwSite(frames)?.index ?: 0 else 0)
        if (breakpoint != null) {
            val log = (breakpoint as? XLineBreakpoint<*>)?.logExpressionObject?.takeIf { it.expression.isNotBlank() }?.let { evaluateLog(stop, context, it) }
            if (!session.breakpointReached(breakpoint, log, context)) delve.resume("continue")
        } else session.positionReached(context)
    }

    /** The "Evaluate and log" expression of a breakpoint, in Go syntax, at the top frame. */
    private fun evaluateLog(stop: DelveStop, context: GoktSuspendContext, expression: XExpression): String = try {
        val frame = context.top
        GoktValues.render(delve.eval(stop.goroutineId, frame.index, GoktNames.translateExpression(expression.expression, null), recurse = 3)).text
    } catch (e: Exception) { "<${e.message}>" }

    override fun exited(stop: DelveStop) {
        // the process handler ends with gokt debug; the session ends with it
        ApplicationManager.getApplication().invokeLater { session.stop() }
    }

    override fun failed(e: Exception) {
        session.reportError("gokotlin: lost the connection to Delve: ${e.message}")
        session.stop()
    }

    private fun position(file: String?, line: Int): XSourcePosition? {
        val vf = file?.let { LocalFileSystem.getInstance().findFileByPath(it) } ?: return null
        return XDebuggerUtil.getInstance().createPosition(vf, line - 1)
    }

    /** The kind of the line [line] (1-based) of the source [file]: the step filter asks it for the `fun` / `try` / class header lines the generated glue is mapped to. */
    private fun lineKindOf(file: String, line: Int): LineKind = ReadAction.compute<LineKind, RuntimeException> {
        val vf = LocalFileSystem.getInstance().findFileByPath(file) ?: return@compute LineKind.CODE
        val document = FileDocumentManager.getInstance().getDocument(vf) ?: return@compute LineKind.CODE
        if (line < 1 || line > document.lineCount) LineKind.CODE
        else LineKinds.of(document.charsSequence.subSequence(document.getLineStartOffset(line - 1), document.getLineEndOffset(line - 1)).toString()).let { kind ->
            if (kind == LineKind.CODE && GoktPsi.isInitCode(session.project, document, line - 1)) LineKind.INIT_CODE else kind
        }
    }

    private fun shownFrames(frames: List<DelveFrame>, from: Int): List<DelveFrame> {
        val rest = frames.drop(from)
        if (GoktSettings.getInstance().showLibraryFrames) return rest
        return GoktFrames.userFrames(rest).ifEmpty { rest }
    }

    private inner class GoktSuspendContext(private val stop: DelveStop, frames: List<DelveFrame>, from: Int) : XSuspendContext() {
        private val stack = GoktExecutionStack(stop.goroutineId, "goroutine ${stop.goroutineId}", shownFrames(frames, from).ifEmpty { listOf(DelveFrame(0, stop.file ?: "", stop.line, stop.function ?: "?")) })
        val top: DelveFrame get() = stack.frames.first()
        override fun getActiveExecutionStack(): XExecutionStack = stack

        /** The other goroutines that are in Kotlin code (the goroutine view; the Go plugin's one is not available without GoLand). */
        override fun computeExecutionStacks(container: XExecutionStackContainer) {
            ApplicationManager.getApplication().executeOnPooledThread {
                try {
                    val others = delve.goroutines().filter { it.id != stop.goroutineId && GoktFrames.isUserFile(it.file) }
                        .map { GoktExecutionStack(it.id, "goroutine ${it.id}: ${GoktFrames.displayName(it.function)}", null, DelveFrame(0, it.file, it.line, it.function)) }
                    container.addExecutionStack(others, true)
                } catch (e: Exception) { container.errorOccurred(e.message ?: "goroutines failed") }
            }
        }
    }

    private inner class GoktExecutionStack(private val goroutine: Long, name: String, known: List<DelveFrame>?, first: DelveFrame? = null) : XExecutionStack(name, AllIcons.Debugger.ThreadSuspended) {
        private val loaded: List<DelveFrame>? = known
        private val topFrame = (known?.firstOrNull() ?: first)!!
        val frames: List<DelveFrame> get() = loaded ?: listOf(topFrame)
        private val top = GoktFrame(goroutine, topFrame)
        override fun getTopFrame(): XStackFrame = top

        override fun computeStackFrames(firstFrameIndex: Int, container: XStackFrameContainer) {
            ApplicationManager.getApplication().executeOnPooledThread {
                try {
                    val all = loaded ?: shownFrames(delve.stack(goroutine), 0)
                    container.addStackFrames(all.drop(firstFrameIndex).map { GoktFrame(goroutine, it) }, true)
                } catch (e: Exception) { container.errorOccurred(e.message ?: "stack trace failed") }
            }
        }
    }

    private inner class GoktFrame(private val goroutine: Long, private val frame: DelveFrame) : XStackFrame() {
        override fun getSourcePosition(): XSourcePosition? = position(frame.file, frame.line)

        override fun customizePresentation(component: ColoredTextContainer) {
            val user = GoktFrames.isUserFile(frame.file)
            component.append(if (user) GoktFrames.displayName(frame.function) else frame.function.substringAfterLast('/'), if (user) SimpleTextAttributes.REGULAR_ATTRIBUTES else SimpleTextAttributes.GRAYED_ATTRIBUTES)
            component.append("  ${frame.file.substringAfterLast('/')}:${frame.line}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
            component.setIcon(AllIcons.Debugger.Frame)
        }

        private val receiver: String? get() = Regex("""^main\.\(\*?(\w+)\)""").find(frame.function)?.groupValues?.get(1)?.removeSuffix("Base")?.let(GoktNames::receiverOf)

        /** Go syntax over the generated names (S8-11): `this` is the receiver, Kotlin names that Go spells differently are mapped, and a hint when the text looks like Kotlin. */
        override fun getEvaluator(): XDebuggerEvaluator = object : XDebuggerEvaluator() {
            override fun evaluate(expression: String, callback: XEvaluationCallback, expressionPosition: XSourcePosition?) {
                ApplicationManager.getApplication().executeOnPooledThread {
                    val go = GoktNames.translateExpression(expression, receiver)
                    try {
                        callback.evaluated(GoktValue(expression, delve.eval(goroutine, frame.index, go, recurse = 4), goroutine, frame.index))
                    } catch (e: Exception) {
                        val hint = GoktNames.kotlinSyntaxHint(expression)
                        callback.errorOccurred(listOfNotNull(e.message, hint).joinToString("\n"))
                    }
                }
            }
        }

        override fun computeChildren(node: XCompositeNode) {
            ApplicationManager.getApplication().executeOnPooledThread {
                try {
                    val (args, locals) = delve.frameVariables(goroutine, frame.index, recurse = 4)
                    val list = XValueChildrenList()
                    GoktValues.frameVariables(frame.function, args, locals).forEach { (name, variable) -> list.add(name, GoktValue(name, deeper(variable), goroutine, frame.index)) }
                    node.addChildren(list, true)
                } catch (e: Exception) { node.setErrorMessage(e.message ?: "locals failed") }
            }
        }

        /** An exception variable is loaded deeper (the message sits at the bottom of the embedding chain). */
        private fun deeper(v: DelveVariable): DelveVariable =
            if (v.type.endsWith("Throwable") || v.type.endsWith("Exception") || v.type.endsWith("Error")) try { delve.eval(goroutine, frame.index, v.name, recurse = 12) } catch (_: Exception) { v } else v
    }

    private inner class GoktValue(private val name: String, private val v: DelveVariable, private val goroutine: Long, private val frame: Int) : XValue() {
        private val rendered = GoktValues.render(v)

        override fun computePresentation(node: XValueNode, place: XValuePlace) {
            val enum = GoktValues.enumParts(v)
            val hasChildren = rendered.children.isNotEmpty()
            val icon = if (hasChildren) AllIcons.Debugger.Value else AllIcons.Nodes.Variable
            if (enum != null) {
                // the Kotlin name of an entry is in the generated table `colorNames`
                ApplicationManager.getApplication().executeOnPooledThread {
                    val entry = try { delve.eval(goroutine, frame, "${GoktValues.className(v.type).replaceFirstChar { it.lowercaseChar() }}Names[${enum.second}]").value } catch (_: Exception) { null }
                    node.setPresentation(icon, GoktValues.kotlinType(v.type), entry?.let { "${GoktValues.className(v.type)}.$it" } ?: rendered.text, false)
                }
            } else node.setPresentation(icon, GoktValues.kotlinType(v.type), rendered.text, hasChildren)
        }

        override fun computeChildren(node: XCompositeNode) {
            val list = XValueChildrenList()
            rendered.children.forEach { list.add(it.name, GoktValue(it.name, it.value, goroutine, frame)) }
            node.addChildren(list, true)
        }
    }
}
