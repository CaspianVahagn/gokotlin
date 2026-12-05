package gokotlin.intellij

import com.intellij.execution.configurations.RunProfile
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RunnerSettings
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.runners.AsyncProgramRunner
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.runners.RunContentBuilder
import com.intellij.execution.filters.TextConsoleBuilderFactory
import com.intellij.execution.ui.ConsoleViewContentType
import com.intellij.execution.ui.RunContentDescriptor
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.util.Key
import com.intellij.xdebugger.XDebugProcess
import com.intellij.xdebugger.XDebugProcessStarter
import com.intellij.xdebugger.XDebugSession
import com.intellij.xdebugger.XDebuggerManager
import org.jetbrains.concurrency.AsyncPromise
import org.jetbrains.concurrency.Promise
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Run = `gokt run` in the Run window. Debug = `gokt debug --listen 127.0.0.1:0` (builds, starts Delve with the program stopped at its entry), wait for Delve's
 * `API server listening at:` line, attach a [GoktDebugProcess] and let it set the gutter breakpoints (ADR-0012).
 */
class GoktProgramRunner : AsyncProgramRunner<RunnerSettings>() {
    override fun getRunnerId(): String = "GoktProgramRunner"

    override fun canRun(executorId: String, profile: RunProfile): Boolean =
        profile is GoktRunConfiguration && (executorId == DefaultRunExecutor.EXECUTOR_ID || executorId == DefaultDebugExecutor.EXECUTOR_ID)

    override fun execute(environment: ExecutionEnvironment, state: RunProfileState): Promise<RunContentDescriptor?> {
        val promise = AsyncPromise<RunContentDescriptor?>()
        val debug = (state as GoktRunState).debug
        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val result = state.execute(environment.executor, this)
                val handler = result.processHandler
                val listening = CountDownLatch(1)
                var found: String? = null
                if (debug) handler.addProcessListener(object : ProcessListener {
                    private val text = StringBuilder()
                    override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                        text.append(event.text)
                        GoktLaunch.LISTENING.find(text)?.let { found = it.groupValues[1]; listening.countDown() }
                    }
                    override fun processTerminated(event: ProcessEvent) { listening.countDown() }
                })
                handler.startNotify()
                val attach = debug && listening.await(300, TimeUnit.SECONDS) && found != null
                ApplicationManager.getApplication().invokeLater({
                    try {
                        if (!attach) {
                            // `gokt run`, or a debug build that failed: the console shows the output (compiler diagnostics)
                            promise.setResult(RunContentBuilder(result, environment).showRunContent(environment.contentToReuse))
                        } else {
                            val client = DelveClient.connect(found.orEmpty())
                            val starter = object : XDebugProcessStarter() {
                                override fun start(session: XDebugSession): XDebugProcess = GoktDebugProcess(session, client, handler, result.executionConsole)
                            }
                            promise.setResult(XDebuggerManager.getInstance(environment.project).newSessionBuilder(starter).environment(environment).startSession().runContentDescriptor)
                        }
                    } catch (e: Throwable) { promise.setError(e) }
                }, ModalityState.any())
            } catch (e: GoktToolMissingException) {
                // one balloon with the way to the settings, and the same text in the Run window
                ApplicationManager.getApplication().invokeLater({
                    try {
                        GoktToolMissingException.notify(environment.project, e.message.orEmpty())
                        val console = TextConsoleBuilderFactory.getInstance().createBuilder(environment.project).console
                        console.print(e.message.orEmpty() + "\n", ConsoleViewContentType.ERROR_OUTPUT)
                        promise.setResult(RunContentDescriptor(console, null, console.component, environment.runProfile.name))
                    } catch (t: Throwable) { promise.setError(t) }
                }, ModalityState.any())
            } catch (e: Throwable) { promise.setError(e) }
        }
        return promise
    }
}
