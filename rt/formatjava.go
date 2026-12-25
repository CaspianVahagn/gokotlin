package rt

import (
	"math"
	"strconv"
	"strings"
)

// The numbers of Kotlin's "%.2f".format(x) and its flags (ADR-0063). Java rounds the shortest decimal digits of the number half up
// ("%.2f" of 1.005 is "1.01"); Go's fmt rounds the exact binary value ("1.00"). Numbers are written with a decimal point (Locale.ROOT).

// FormatFixed is Kotlin's "%.Nf" of x, N being precision.
func FormatFixed(x float64, precision int) string {
	if s, ok := notFinite(x); ok {
		return s
	}
	digits, exp := shortestDigits(x)
	digits, exp = roundDigits(digits, exp, exp+1+precision)
	// the digit of 10^i is digits[exp-i]
	var sb strings.Builder
	if math.Signbit(x) {
		sb.WriteByte('-')
	}
	for i := max(exp, 0); i >= -precision; i-- {
		if i == -1 {
			sb.WriteByte('.')
		}
		if j := exp - i; j >= 0 && j < len(digits) {
			sb.WriteByte(digits[j])
		} else {
			sb.WriteByte('0')
		}
	}
	return sb.String()
}

// FormatExp is Kotlin's "%.Ne" of x, N being precision: "1.50e+01".
func FormatExp(x float64, precision int) string {
	if s, ok := notFinite(x); ok {
		return s
	}
	digits, exp := shortestDigits(x)
	digits, exp = roundDigits(digits, exp, precision+1)
	if x == 0 {
		exp = 0
	}
	var sb strings.Builder
	if math.Signbit(x) {
		sb.WriteByte('-')
	}
	for i := 0; i <= precision; i++ {
		if i == 1 {
			sb.WriteByte('.')
		}
		if i < len(digits) {
			sb.WriteByte(digits[i])
		} else {
			sb.WriteByte('0')
		}
	}
	sb.WriteByte('e')
	if exp < 0 {
		sb.WriteByte('-')
		exp = -exp
	} else {
		sb.WriteByte('+')
	}
	if exp < 10 {
		sb.WriteByte('0')
	}
	sb.WriteString(strconv.Itoa(exp))
	return sb.String()
}

// FormatFixedOrNull is FormatFixed of a nullable number. Java writes "null" for null, cut to the precision.
func FormatFixedOrNull[F ~float32 | ~float64](x *F, precision int) string {
	if x == nil {
		return "null"[:min(precision, 4)]
	}
	return FormatFixed(float64(*x), precision)
}

// FormatExpOrNull is FormatExp of a nullable number.
func FormatExpOrNull[F ~float32 | ~float64](x *F, precision int) string {
	if x == nil {
		return "null"[:min(precision, 4)]
	}
	return FormatExp(float64(*x), precision)
}

// GroupDigits is the flag ",": commas between the thousands of the integer part of the number s. A text that is no number stays.
func GroupDigits(s string) string {
	start := 0
	if strings.HasPrefix(s, "-") {
		start = 1
	}
	end := start
	for end < len(s) && s[end] >= '0' && s[end] <= '9' {
		end++
	}
	if end-start <= 3 {
		return s
	}
	var sb strings.Builder
	sb.WriteString(s[:start])
	for i := start; i < end; i++ {
		if i > start && (end-i)%3 == 0 {
			sb.WriteByte(',')
		}
		sb.WriteByte(s[i])
	}
	sb.WriteString(s[end:])
	return sb.String()
}

// PlusSign is the flag "+": a number that is not negative gets one. NaN and null do not.
func PlusSign(s string) string {
	if s == "" || s[0] == '-' || s == "NaN" || s[0] == 'n' {
		return s
	}
	return "+" + s
}

// ZeroPad is the flag "0": zeros after the sign, up to width characters. What has no digits (NaN, Infinity, null) is padded with spaces.
func ZeroPad(s string, width int) string {
	n := width - len(s)
	if n <= 0 {
		return s
	}
	sign := 0
	if s != "" && (s[0] == '-' || s[0] == '+') {
		sign = 1
	}
	if sign == len(s) || s[sign] < '0' || s[sign] > '9' {
		return strings.Repeat(" ", n) + s
	}
	return s[:sign] + strings.Repeat("0", n) + s[sign:]
}

func notFinite(x float64) (string, bool) {
	switch {
	case math.IsNaN(x):
		return "NaN", true
	case math.IsInf(x, 1):
		return "Infinity", true
	case math.IsInf(x, -1):
		return "-Infinity", true
	}
	return "", false
}

// shortestDigits gives the digits of Java's Double.toString of |x| and the power of ten of the first one.
func shortestDigits(x float64) (string, int) {
	x = math.Abs(x)
	s := strconv.FormatFloat(x, 'e', -1, 64)
	if s[1] == 'e' && x != 0 {
		// one digit: Java picks the closest two digit decimal then (4.9E-324)
		if two := strconv.FormatFloat(x, 'e', 1, 64); roundTrips(two, x, 64) {
			s = two
		}
	}
	mant, expText, _ := strings.Cut(s, "e")
	exp, _ := strconv.Atoi(expText)
	return strings.Replace(mant, ".", "", 1), exp
}

// roundDigits cuts digits to n of them, half up; exp grows when the carry gives one digit more.
func roundDigits(digits string, exp, n int) (string, int) {
	if n >= len(digits) {
		return digits, exp
	}
	if n < 0 || (n == 0 && digits[0] < '5') {
		return "", exp
	}
	up := digits[n] >= '5'
	b := []byte(digits[:n])
	for i := n - 1; up && i >= 0; i-- {
		if b[i] == '9' {
			b[i] = '0'
		} else {
			b[i]++
			up = false
		}
	}
	if up {
		return "1" + string(b), exp + 1
	}
	return string(b), exp
}
