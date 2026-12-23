// Package opts has the optional numbers and named slices of Go APIs such as paho.golang and flag (P-442).
package opts

import (
	"fmt"
	"strings"
	"time"
)

// Level is a named string type.
type Level string

// High is a level.
const High Level = "high"

// Props holds one pointer per optional number.
type Props struct {
	Expiry  *uint32
	Max     *uint16
	QoS     *uint8
	Size    *int64
	Offset  *int32
	Addr    *uintptr
	Wide    *uint64
	Count   *int
	Ratio   *float32
	Timeout *time.Duration
	Level   *Level
	Waits   []*time.Duration
	User    UserProperties
	Header  *Header
	// Grid has no Kotlin form that converts.
	Grid [2][2]uint32
}

// Default is a package variable of an optional number.
var Default *uint32

// Text shows what Go sees.
func (p *Props) Text() string {
	var sb strings.Builder
	show(&sb, "expiry", p.Expiry)
	show(&sb, "max", p.Max)
	show(&sb, "qos", p.QoS)
	show(&sb, "size", p.Size)
	show(&sb, "offset", p.Offset)
	show(&sb, "addr", p.Addr)
	show(&sb, "wide", p.Wide)
	show(&sb, "count", p.Count)
	show(&sb, "ratio", p.Ratio)
	show(&sb, "timeout", p.Timeout)
	show(&sb, "level", p.Level)
	return strings.TrimSpace(sb.String())
}

func show[T any](sb *strings.Builder, name string, p *T) {
	if p == nil {
		fmt.Fprintf(sb, "%s=nil ", name)
		return
	}
	fmt.Fprintf(sb, "%s=%v ", name, *p)
}

// Bump writes through the pointer that the field holds.
func (p *Props) Bump() {
	if p.Expiry != nil {
		*p.Expiry++
	}
	if p.Timeout != nil {
		*p.Timeout += time.Second
	}
}

// Expiry32 is a result *uint32, nil for 0.
func Expiry32(v uint32) *uint32 {
	if v == 0 {
		return nil
	}
	return &v
}

// Offset32 is a result *int32 with an error.
func Offset32(v int32) (*int32, error) {
	if v < 0 {
		return nil, fmt.Errorf("negative: %d", v)
	}
	return &v, nil
}

// Both has two results of which one is an optional number.
func Both(v uint32) (*uint32, string) { return Expiry32(v), "both" }

// Wait is a pointer to a named number.
func Wait(d time.Duration) *time.Duration {
	if d == 0 {
		return nil
	}
	return &d
}

// AddWait writes through its parameter.
func AddWait(d *time.Duration, by time.Duration) {
	if d != nil {
		*d += by
	}
}

// SumWaits adds the waits that are there.
func SumWaits(ds []*time.Duration) time.Duration {
	var sum time.Duration
	for _, d := range ds {
		if d != nil {
			sum += *d
		}
	}
	return sum
}

// UserProperty is a pair.
type UserProperty struct{ Key, Value string }

// UserProperties is a named slice whose helper returns the slice.
type UserProperties []UserProperty

// Add appends in place and returns the receiver.
func (u *UserProperties) Add(key, value string) *UserProperties {
	*u = append(*u, UserProperty{key, value})
	return u
}

// With returns a new slice.
func (u UserProperties) With(key, value string) UserProperties {
	return append(u[:len(u):len(u)], UserProperty{key, value})
}

// Text shows the pairs.
func (u UserProperties) Text() string { return fmt.Sprint([]UserProperty(u)) }

// Header is a named map with methods.
type Header map[string]string

// Set stores a value.
func (h Header) Set(k, v string) { h[k] = v }

// Waiter is implemented in Kotlin.
type Waiter interface {
	Wait(base *time.Duration) *time.Duration
}

// Ask calls w.
func Ask(w Waiter, d *time.Duration) string {
	r := w.Wait(d)
	if r == nil {
		return "nil"
	}
	return r.String()
}
