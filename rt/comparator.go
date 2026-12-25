package rt

import (
	"cmp"
	"unicode"
	"unicode/utf8"
)

// Comparator is Kotlin's kotlin.Comparator<T> (P-129): the Go interface of the method Compare(a, b T) int that a class or companion object of the user's
// code implements (its compare()). Negative: a comes first, zero: equal, positive: b comes first. A Go func is one through ComparatorFunc.
type Comparator[T any] interface {
	Compare(a, b T) int
}

// ComparatorFunc is the func value behind `Comparator<T> { a, b -> ... }` and a lambda given where a Comparator is expected (a SAM conversion).
type ComparatorFunc[T any] func(a, b T) int

// Compare calls the func.
func (f ComparatorFunc[T]) Compare(a, b T) int { return f(a, b) }

// CaseInsensitiveOrder is String.CASE_INSENSITIVE_ORDER: [CompareIgnoreCase] as a Comparator.
var CaseInsensitiveOrder Comparator[string] = ComparatorFunc[string](CompareIgnoreCase)

// CompareIgnoreCase compares code point by code point: two different ones by their upper case, then by the lower case of that, as Kotlin/JVM's
// CASE_INSENSITIVE_ORDER does it for each Char; the first difference is the result, else the difference of the lengths in code points.
// An invalid byte is U+FFFD.
func CompareIgnoreCase(a, b string) int {
	for a != "" && b != "" {
		ra, na := utf8.DecodeRuneInString(a)
		rb, nb := utf8.DecodeRuneInString(b)
		if ra != rb {
			ua, ub := unicode.ToUpper(ra), unicode.ToUpper(rb)
			if ua != ub {
				if la, lb := unicode.ToLower(ua), unicode.ToLower(ub); la != lb {
					return int(la) - int(lb)
				}
			}
		}
		a, b = a[na:], b[nb:]
	}
	return utf8.RuneCountInString(a) - utf8.RuneCountInString(b)
}

// ComparePtrs is compareValues of two nullable keys of a Go ordered type (`Int?`, `String?`): null first, -1 / 0 / 1, without boxing them into `any`.
func ComparePtrs[T cmp.Ordered](a, b *T) int {
	if a == nil || b == nil {
		return compareNil(a == nil, b == nil)
	}
	return cmp.Compare(*a, *b)
}

// CompareFloatPtrs is [ComparePtrs] for `Float?` and `Double?`, in Kotlin's order of them ([CompareDoubles]).
func CompareFloatPtrs[T ~float32 | ~float64](a, b *T) int {
	if a == nil || b == nil {
		return compareNil(a == nil, b == nil)
	}
	return CompareDoubles(float64(*a), float64(*b))
}

func compareNil(a, b bool) int {
	switch {
	case a && b:
		return 0
	case a:
		return -1
	}
	return 1
}
