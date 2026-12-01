package rt

import (
	"math"
	"strconv"
	"strings"
)

// FormatDouble renders x the way Kotlin's Double.toString does: the shortest decimal that reads back as x,
// plain notation for 1e-3 <= |x| < 1e7 (always with a fraction digit: "5.0"), otherwise scientific "1.0E10".
// NaN, Infinity and -Infinity keep their Kotlin spelling.
func FormatDouble(x float64) string { return format(x, 64) }

// FormatFloat is FormatDouble for a Kotlin Float: the shortest decimal that reads back as the 32 bit value.
func FormatFloat(x float32) string { return format(float64(x), 32) }

func format(x float64, bits int) string {
	switch {
	case math.IsNaN(x):
		return "NaN"
	case math.IsInf(x, 1):
		return "Infinity"
	case math.IsInf(x, -1):
		return "-Infinity"
	case x == 0:
		if math.Signbit(x) {
			return "-0.0"
		}
		return "0.0"
	}
	// shortest digits in scientific form: [-]d[.ddd]e(+|-)XX
	s := strconv.FormatFloat(x, 'e', -1, bits)
	if len(strings.Replace(strings.SplitN(s, "e", 2)[0], ".", "", 1)) == 1 {
		// Java picks the closest two digit decimal when one digit would do (Double.MIN_VALUE is 4.9E-324, not 5.0E-324)
		if two := strconv.FormatFloat(x, 'e', 1, bits); roundTrips(two, x, bits) {
			s = two
		}
	}
	sign := ""
	if s[0] == '-' {
		sign, s = "-", s[1:]
	}
	mant, expText, _ := strings.Cut(s, "e")
	exp, _ := strconv.Atoi(expText)
	digits := strings.TrimRight(strings.Replace(mant, ".", "", 1), "0")
	if digits == "" {
		digits = "0"
	}

	var sb strings.Builder
	sb.WriteString(sign)
	switch {
	case exp >= 0 && exp < 7:
		// integer part is digits[:exp+1], zero padded when the number has no more digits
		if len(digits) <= exp+1 {
			sb.WriteString(digits)
			sb.WriteString(strings.Repeat("0", exp+1-len(digits)))
			sb.WriteString(".0")
		} else {
			sb.WriteString(digits[:exp+1])
			sb.WriteByte('.')
			sb.WriteString(digits[exp+1:])
		}
	case exp >= -3 && exp < 0:
		sb.WriteString("0.")
		sb.WriteString(strings.Repeat("0", -exp-1))
		sb.WriteString(digits)
	default:
		sb.WriteByte(digits[0])
		sb.WriteByte('.')
		if len(digits) > 1 {
			sb.WriteString(digits[1:])
		} else {
			sb.WriteByte('0')
		}
		sb.WriteByte('E')
		sb.WriteString(strconv.Itoa(exp))
	}
	return sb.String()
}

func roundTrips(s string, x float64, bits int) bool {
	back, err := strconv.ParseFloat(s, bits)
	return err == nil && back == x
}
