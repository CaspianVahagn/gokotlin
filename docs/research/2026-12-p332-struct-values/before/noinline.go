package before

// Hand-added in both variants: a use of the value through its interface in a function that Go does not inline (goktmark's
// firstRuneOf / lastRuneOf are too large to inline). With inlining Go devirtualises the call and the value stays on the stack.

//go:noinline
func sizeOfNoInline(v Value, source []int8) int {
	return v.Size(source)
}

func TotalSizeNoInline(texts []*Text, source []int8) int {
	n := 0
	for _, t := range texts {
		n += sizeOfNoInline(t.Value, source)
	}
	return n
}
