package rt

// RecvOk is `ch.receiveOk()` (S5-06): the receive `v, ok := <-ch` as one value. `ok` is false when the channel is closed and drained, `v` is then the zero value.
func RecvOk[T any](ch <-chan T) *Pair[T, bool] {
	v, ok := <-ch
	return &Pair[T, bool]{First: v, Second: ok}
}
