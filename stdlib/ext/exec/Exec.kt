// gokt-ext-go: os/exec context errors strings os bufio syscall time
//
// P-282 (ADR-0038, spec 08 section 5): process execution over `os/exec`. A compiler-shipped extension source: every declaration is `inline`, so it emits no Go of its own.
// The receiver of the `command { }` block is the bound `*exec.Cmd`: every Go field is already a property (`dir`, `env`, `stdin`, `stdout`, `stderr`, `waitDelay`) and `run()`, `start()`, `wait()`,
// `output()` work on it. Arguments never go through a shell (a shell is `command("sh", "-c", script)`). Output is not trimmed. P-286: `forEachOutputLine` streams stdout, `terminateGracefully` stops a context command with SIGTERM first. Pipelines are later.
@file:Suppress("NOTHING_TO_INLINE")

package gokotlin.exec

import go.context.Context
import go.errors.`is`
import go.os.exec.Cmd
import go.os.exec.ExitError
import go.os.exec.command as execCommand
import go.os.exec.commandContext as execCommandContext
import go.os.exec.errWaitDelay
import go.bufio.newScanner
import go.strings.newReader
import go.syscall.SIGTERM
import go.time.Duration

/** `exec.Command(name, args...)`, then [configure] runs with the `Cmd` as receiver; the command is returned, not started. */
inline fun command(name: String, vararg args: String, configure: Cmd.() -> Unit): Cmd {
    val c = execCommand(name, *args)
    c.configure()
    return c
}

/** `exec.CommandContext(ctx, name, args...)`: like [command], the process is killed when [ctx] is done (`Cancel`, bounded by `waitDelay`). */
inline fun command(ctx: Context, name: String, vararg args: String, configure: Cmd.() -> Unit): Cmd {
    val c = execCommandContext(ctx, name, *args)
    c.configure()
    return c
}

/** `c.Env = append(os.Environ(), kv...)`: the environment of this process plus [kv] (`"KEY=value"`); a later entry wins. */
inline fun Cmd.inheritEnv(vararg kv: String) {
    // P-308: `os.Environ()` is a new slice on every call, so the entries are appended to it (no copy first)
    env = gokotlin.internal.appendToFresh(go.os.environ(), *kv)
}

/** `c.Env = append(os.Environ(), kv...)` for a list of `"KEY=value"` entries. */
inline fun Cmd.inheritEnv(kv: List<String>) {
    env = gokotlin.internal.appendAllToFresh(go.os.environ(), kv)
}

/** `c.Stdin = os.Stdin; c.Stdout = os.Stdout; c.Stderr = os.Stderr`: the child uses the terminal of this process. */
inline fun Cmd.inheritIO() {
    stdin = go.os.stdin
    stdout = go.os.stdout
    stderr = go.os.stderr
}

/** `c.Stdin = strings.NewReader(text)`. */
inline fun Cmd.stdinText(text: String) {
    stdin = newReader(text)
}

/** `string(c.Output())`: standard output, untrimmed (`.trimEnd()` for a line). A non-zero exit throws the `GoError` of the `ExitError`; [exitCode] and [stderrText] read it (stderr is captured when `stderr` is not set). */
inline fun Cmd.outputText(): String = output().decodeToString()

/** `string(c.CombinedOutput())`: standard output and standard error in one string, untrimmed. */
inline fun Cmd.combinedText(): String = combinedOutput().decodeToString()

/**
 * Runs the command and returns its exit status instead of throwing for a non-zero exit (`ExitCode()`, -1 when a signal killed it; also for `exec.ErrWaitDelay`).
 * Every other error (not found, a start failure, an error of a writer after the process exited) is thrown.
 */
inline fun Cmd.runExitCode(): Int {
    var code = 0
    try {
        run()
    } catch (e: GoError) {
        val ee = e.err
        code = if (ee is ExitError) ee.exitCode()
        else if (`is`(e, errWaitDelay)) processState!!.exitCode()
        else throw e
    }
    return code
}

/** The status of the failed process when this error is an `*exec.ExitError` (-1 when a signal killed it), null for any other error. */
inline val GoError.exitCode: Int?
    get() {
        val ee = err
        return if (ee is ExitError) ee.exitCode() else null
    }

/** `ExitError.Stderr` as a string: what `Output()` captured from standard error; empty for any other error or when `stderr` was set. */
inline val GoError.stderrText: String
    get() {
        val ee = err
        return if (ee is ExitError) ee.stderr.decodeToString() else ""
    }

/**
 * Streams standard output line by line (`StdoutPipe`, `Start`, a `bufio.Scanner` loop, `Wait`); the line break is not part of the line. Standard error is not touched (set `stderr`).
 * The process is always waited for. When [onLine] throws, the process is killed and waited for, then the exception goes on. A scanner error (a line over 64 KiB is `bufio.ErrTooLong`) kills and waits too,
 * and is thrown instead of the `Wait` error; otherwise `Wait` throws, so a non-zero exit comes after every line ([exitCode] of the `GoError`). Not named `forEachLine`: that is in `gokotlin.fs`.
 */
inline fun Cmd.forEachOutputLine(onLine: (String) -> Unit) {
    val pipe = stdoutPipe()
    start()
    var scanned = false
    var scanError: GoError? = null
    try {
        val scanner = newScanner(pipe)
        while (scanner.scan()) onLine(scanner.text())
        scanError = scanner.err()
        scanned = scanError == null
    } finally {
        if (!scanned) {
            process!!.killResult()
            waitResult()
        }
    }
    if (scanError != null) throw scanError
    wait()
}

/**
 * For a command made with `command(ctx, ..)`: when the context is done the process gets `SIGTERM` (`Cmd.Cancel`) instead of the kill, and `waitDelay = grace` kills it if it is still running after [grace]
 * (also closing the pipes). `Wait` then returns the error of the context when the process exited with status 0 after the signal, so the exit is clean but the call throws; [exitCode] is null for it.
 * Without a context `Start` fails: Go rejects a `Cancel` on a command that has none.
 */
inline fun Cmd.terminateGracefully(grace: Duration) {
    cancel = {
        process!!.signal(SIGTERM)
        null
    }
    waitDelay = grace
}
