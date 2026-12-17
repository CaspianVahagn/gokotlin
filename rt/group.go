package rt

import (
	"context"
	"sync"
)

// Group is the structured goroutine group of `gokotlin.concurrent.group(ctx) { }` (P-99, ADR-0039): the semantics of golang.org/x/sync/errgroup for
// Kotlin exceptions, on the standard library only. Every goroutine of the group is recovered: the first failure (an exception thrown by the body, a Go
// `error` thrown as a GoError, a Go runtime panic as its Kotlin exception) is stored once and cancels the context of the group; Wait waits for all
// goroutines, cancels the context and throws the stored failure in the goroutine that waits. A body that never fails costs one WaitGroup.Go.
type Group struct {
	wg      sync.WaitGroup
	ctx     context.Context
	cancel  context.CancelFunc
	once    sync.Once
	failure Throwable
}

// NewGroup is a group whose context is a child of parent: it is cancelled by the first failure, by Wait, or when parent is. The context stays registered
// with parent until it is cancelled, so every group must reach Wait or Release: the generated `group { }` defers Release (P-357), which covers a panic of
// its block before Wait.
func NewGroup(parent context.Context) *Group {
	g := &Group{}
	g.ctx, g.cancel = context.WithCancel(parent)
	return g
}

// Context is the context of the group: the one that the goroutines hand to Go libraries, so that a failed sibling stops them.
func (g *Group) Context() context.Context { return g.ctx }

// Go runs f in a new goroutine of the group. A panic of f is recovered and becomes the failure of the group if it is the first.
func (g *Group) Go(f func()) {
	g.wg.Go(func() {
		defer func() {
			if r := recover(); r != nil {
				g.once.Do(func() { g.failure = ToThrowable(r) })
				g.cancel()
			}
		}()
		f()
	})
}

// Wait waits for every goroutine, cancels the context of the group and throws the first failure, if there was one.
func (g *Group) Wait() {
	g.wg.Wait()
	g.cancel()
	if g.failure != nil {
		panic(g.failure)
	}
}

// Release ends a group whose block did not reach Wait (a panic of the block): it cancels the context of the group, waits for its goroutines and does not
// throw their failure, so the panic of the block goes on. After Wait it does nothing: the generated `group { }` defers it (P-357), so that a group that
// is left by a panic is not kept registered with its parent. Like the end of a Kotlin coroutine scope, it waits for the goroutines, which must return once
// their context is cancelled.
func (g *Group) Release() {
	g.cancel()
	g.wg.Wait()
}
