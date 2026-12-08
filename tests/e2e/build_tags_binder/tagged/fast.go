//go:build fast

package tagged

// Mode is the build of the tag fast.
func Mode() string { return "fast" }

// FastOnly exists with the tag fast.
func FastOnly() int { return 2 }
