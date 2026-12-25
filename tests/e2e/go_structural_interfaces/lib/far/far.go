// Package far has an interface over the types of base.
package far

import "example.com/lib/base"

type Visitor interface {
	Visit(s base.Speaker, p *base.Pen) string
	Find(name string) *base.Pen
	Load(name string) (*base.Pen, error)
}

func Use(v Visitor) string { return v.Visit(nil, nil) }
