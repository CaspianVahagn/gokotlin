//go:build !fast

package tagged

// Mode is the build of no tag.
func Mode() string { return "plain" }

// PlainOnly exists without the tag fast.
func PlainOnly() int { return 1 }
