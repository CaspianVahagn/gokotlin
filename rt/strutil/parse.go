package strutil

import (
	"strconv"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// The conversions of a String to the small and the unsigned numbers and to Boolean (P-500), with Kotlin's exceptions.

func parseSigned(s string, radix, bits int) (int64, bool) {
	checkRadix(radix)
	n, err := strconv.ParseInt(s, radix, bits)
	return n, err == nil
}

func valueError(s string, radix int) rt.Throwable {
	if _, err := strconv.ParseInt(s, radix, 64); err == nil {
		return rt.NewNumberFormatException(rt.Ptr("Value out of range. Value:\""+s+"\" Radix:"+strconv.Itoa(radix)), nil)
	}
	return numberFormatError(s)
}

// ParseInt8 is Kotlin's String.toByte.
func ParseInt8(s string, radix int) int8 {
	n, ok := parseSigned(s, radix, 8)
	if !ok {
		panic(valueError(s, radix))
	}
	return int8(n)
}

// ParseInt8OrNil is Kotlin's String.toByteOrNull.
func ParseInt8OrNil(s string, radix int) *int8 {
	n, ok := parseSigned(s, radix, 8)
	if !ok {
		return nil
	}
	return rt.Ptr(int8(n))
}

// ParseInt16 is Kotlin's String.toShort.
func ParseInt16(s string, radix int) int16 {
	n, ok := parseSigned(s, radix, 16)
	if !ok {
		panic(valueError(s, radix))
	}
	return int16(n)
}

// ParseInt16OrNil is Kotlin's String.toShortOrNull.
func ParseInt16OrNil(s string, radix int) *int16 {
	n, ok := parseSigned(s, radix, 16)
	if !ok {
		return nil
	}
	return rt.Ptr(int16(n))
}

func parseUnsigned(s string, limit uint64) (uint64, bool) {
	n := ParseUint64OrNil(s)
	if n == nil || *n > limit {
		return 0, false
	}
	return *n, true
}

func unsigned(s string, limit uint64) uint64 {
	n, ok := parseUnsigned(s, limit)
	if !ok {
		panic(rt.NewNumberFormatException(rt.Ptr("Invalid number format: '"+s+"'"), nil))
	}
	return n
}

// ParseUint is Kotlin's String.toUInt: ASCII digits, a leading + allowed, at most 2^32 - 1.
func ParseUint(s string) uint { return uint(unsigned(s, 1<<32-1)) }

// ParseUint16 is Kotlin's String.toUShort.
func ParseUint16(s string) uint16 { return uint16(unsigned(s, 1<<16-1)) }

// ParseUint8 is Kotlin's String.toUByte.
func ParseUint8(s string) uint8 { return uint8(unsigned(s, 1<<8-1)) }

// ParseUintOrNil is Kotlin's String.toUIntOrNull.
func ParseUintOrNil(s string) *uint {
	if n, ok := parseUnsigned(s, 1<<32-1); ok {
		return rt.Ptr(uint(n))
	}
	return nil
}

// ParseUint16OrNil is Kotlin's String.toUShortOrNull.
func ParseUint16OrNil(s string) *uint16 {
	if n, ok := parseUnsigned(s, 1<<16-1); ok {
		return rt.Ptr(uint16(n))
	}
	return nil
}

// ParseUint8OrNil is Kotlin's String.toUByteOrNull.
func ParseUint8OrNil(s string) *uint8 {
	if n, ok := parseUnsigned(s, 1<<8-1); ok {
		return rt.Ptr(uint8(n))
	}
	return nil
}

// ParseBoolStrict is Kotlin's String.toBooleanStrict: "true" or "false", else an IllegalArgumentException.
func ParseBoolStrict(s string) bool {
	if b := ParseBoolStrictOrNil(s); b != nil {
		return *b
	}
	panic(rt.NewIllegalArgumentException(rt.Ptr("The string doesn't represent a boolean value: "+s), nil))
}

// ParseBoolStrictOrNil is Kotlin's String.toBooleanStrictOrNull.
func ParseBoolStrictOrNil(s string) *bool {
	switch s {
	case "true":
		return rt.Ptr(true)
	case "false":
		return rt.Ptr(false)
	}
	return nil
}
