@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package gokotlin.sync

import gokotlin.internal.GoIntrinsic

// The Go `sync` package, the one type that `go { … }` needs until the Go bindings (S5-04) exist (S5-05).

/**
 * A Go `*sync.WaitGroup` (TypeMapper, as `StringBuilder` is a `*strings.Builder`). `add` before the `go` block that is waited for, `done` at the end of
 * that block (`defer { wg.done() }`), `wait` to join them.
 */
public class WaitGroup {
    @GoIntrinsic("new(sync.WaitGroup)")
    public constructor()

    @GoIntrinsic("\$0.Add(\$1)", statement = true)
    public fun add(delta: Int)

    @GoIntrinsic("\$0.Done()", statement = true)
    public fun done()

    @GoIntrinsic("\$0.Wait()", statement = true)
    public fun wait()
}
