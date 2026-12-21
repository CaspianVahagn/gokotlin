// Package conv has the result and parameter shapes of P-429: a map of structs, unsigned 32 bit slices, a generic alias (gopsutil, gogpu/ui).
package conv

import (
	"sort"

	"example.com/sigs"
)

// Stat is a struct that Go holds by value (disk.IOCountersStat).
type Stat struct {
	Name  string
	Reads uint64
}

// Stats is a map of structs by value (disk.IOCounters).
func Stats() map[string]Stat {
	return map[string]Stat{"sda": {"sda", 10}, "sdb": {"sdb", 20}}
}

// NoStats is a nil map.
func NoStats() map[string]Stat { return nil }

// Total takes a map of structs by value.
func Total(m map[string]Stat) uint64 {
	keys := make([]string, 0, len(m))
	for k := range m {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	var sum uint64
	for _, k := range keys {
		sum = sum*10 + m[k].Reads + uint64(len(m[k].Name))
	}
	return sum
}

// Uids is a []uint32 (process.Uids).
func Uids() []uint32 { return []uint32{1000, 4294967295, 0} }

// NoUids is a nil []uint32.
func NoUids() []uint32 { return nil }

// Sum takes a []uint32.
func Sum(xs []uint32) uint32 {
	var s uint32
	for _, x := range xs {
		s += x
	}
	return s
}

// Echo returns what it takes: the elements are not shared.
func Echo(xs []uint32) []uint32 {
	if len(xs) > 0 {
		xs[0] = 7
	}
	return xs
}

// Codes is a []int32.
func Codes() []int32 { return []int32{-1, 2, 3} }

// Signal is a generic alias of the type of another package (state.Signal).
type Signal[T any] = sigs.Signal[T]

// NewSignal returns the alias type (state.NewSignal).
func NewSignal[T any](v T) Signal[T] { return sigs.New(v) }

// Read reads a signal that comes in as the alias type.
func Read[T any](s Signal[T]) T { return s.Get() }
