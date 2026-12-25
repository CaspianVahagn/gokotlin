package walk

import (
	"go/token"
	"go/types"
	"sort"
	"strconv"
	"strings"
)

// The method set as text (P-540, ADR-0066).
//
// types.Implements needs both types in one type-checker universe, so it answers only for the packages of one load, and
// the bind data of a package may depend on that package alone (its cache key, P-183). MethodSet therefore records, for
// each type, what the answer is made of: every method as one line of text that is equal exactly when Go calls the two
// methods identical (types.Identical of the signatures, and the name with its package when it is unexported). A type
// satisfies an interface when it has all lines of the interface; the stub generator does that comparison over all bound
// packages, whatever imports what.
//
// The set is go/types' own: promotion through embedded fields (unexported ones too), depth and ambiguity are Go's.

// methodSetOf returns the lines of the method set that a Kotlin value of the defined type named has, sorted: the methods
// of *T for a struct, which Kotlin holds as the pointer, of T for every other type (`time.Duration`; a method with a
// pointer receiver is not in it), and the whole method set, embedded and unexported methods included, of an interface.
// Nil when there are none, for an interface that is no method set (a constraint) and for a generic interface.
func methodSetOf(named *types.Named) []string {
	var typ types.Type = named
	if named.TypeParams().Len() > 0 {
		if types.IsInterface(named) {
			return nil
		}
		if typ = overOwnParams(named); typ == nil {
			return nil
		}
	}
	var lines []string
	if it, ok := named.Underlying().(*types.Interface); ok {
		if !it.IsMethodSet() {
			return nil
		}
		for i := 0; i < it.NumMethods(); i++ {
			lines = append(lines, methodLine(it.Method(i)))
		}
	} else {
		if _, ok := named.Underlying().(*types.Struct); ok {
			typ = types.NewPointer(typ)
		}
		ms := types.NewMethodSet(typ)
		for i := 0; i < ms.Len(); i++ {
			if f, ok := ms.At(i).Obj().(*types.Func); ok {
				lines = append(lines, methodLine(f))
			}
		}
	}
	sort.Strings(lines)
	return lines
}

// methodLine is `Name(params) results`, the name of an unexported method with its package (`net/http.push(...)`).
func methodLine(f *types.Func) string {
	var b strings.Builder
	writeName(&b, f)
	signature(&b, f.Signature())
	return b.String()
}

func writeName(b *strings.Builder, o types.Object) {
	if !token.IsExported(o.Name()) && o.Pkg() != nil {
		b.WriteString(o.Pkg().Path())
		b.WriteByte('.')
	}
	b.WriteString(o.Name())
}

// signature writes the parameters and results without their names, which are not part of the identity of a function type.
func signature(b *strings.Builder, sig *types.Signature) {
	if n := sig.TypeParams().Len(); n > 0 { // Go 1.27: a method of its own type parameters satisfies no interface method; the count keeps it apart
		b.WriteString("[" + strconv.Itoa(n) + "]")
	}
	tuple(b, sig.Params(), sig.Variadic())
	if sig.Results().Len() > 0 {
		tuple(b, sig.Results(), false)
	}
}

func tuple(b *strings.Builder, t *types.Tuple, variadic bool) {
	b.WriteByte('(')
	for i := 0; i < t.Len(); i++ {
		if i > 0 {
			b.WriteByte(',')
		}
		if s, ok := t.At(i).Type().(*types.Slice); ok && variadic && i == t.Len()-1 {
			b.WriteString("...")
			identity(b, s.Elem())
			continue
		}
		identity(b, t.At(i).Type())
	}
	b.WriteByte(')')
}

// identity writes t so that two types have the same text exactly when they are identical in Go: aliases are resolved, a
// defined type is its import path and name (each path is one package in the build of one module), a type literal is written out.
func identity(b *strings.Builder, t types.Type) {
	switch t := types.Unalias(t).(type) {
	case *types.Basic:
		if t.Kind() == types.UnsafePointer {
			b.WriteString("unsafe.Pointer")
			return
		}
		b.WriteString(types.Typ[t.Kind()].Name()) // byte is uint8, rune is int32
	case *types.Named:
		if p := t.Obj().Pkg(); p != nil {
			b.WriteString(p.Path())
			b.WriteByte('.')
		}
		b.WriteString(t.Obj().Name())
		if args := t.TypeArgs(); args.Len() > 0 {
			b.WriteByte('[')
			for i := 0; i < args.Len(); i++ {
				if i > 0 {
					b.WriteByte(',')
				}
				identity(b, args.At(i))
			}
			b.WriteByte(']')
		}
	case *types.Pointer:
		b.WriteByte('*')
		identity(b, t.Elem())
	case *types.Slice:
		b.WriteString("[]")
		identity(b, t.Elem())
	case *types.Array:
		b.WriteString("[" + strconv.FormatInt(t.Len(), 10) + "]")
		identity(b, t.Elem())
	case *types.Map:
		b.WriteString("map[")
		identity(b, t.Key())
		b.WriteByte(']')
		identity(b, t.Elem())
	case *types.Chan:
		b.WriteString([]string{types.SendRecv: "chan(", types.SendOnly: "chan<-(", types.RecvOnly: "<-chan("}[t.Dir()])
		identity(b, t.Elem())
		b.WriteByte(')')
	case *types.Signature:
		b.WriteString("func")
		signature(b, t)
	case *types.Struct:
		b.WriteString("struct{")
		for i := 0; i < t.NumFields(); i++ {
			f := t.Field(i)
			if i > 0 {
				b.WriteByte(';')
			}
			if f.Embedded() {
				b.WriteByte('=')
			}
			writeName(b, f)
			b.WriteByte(' ')
			identity(b, f.Type())
			if tag := t.Tag(i); tag != "" {
				b.WriteString(" " + strconv.Quote(tag))
			}
		}
		b.WriteByte('}')
	case *types.Interface:
		ms := make([]string, t.NumMethods())
		for i := range ms {
			ms[i] = methodLine(t.Method(i))
		}
		sort.Strings(ms)
		b.WriteString("interface{" + strings.Join(ms, ";") + "}")
	case *types.TypeParam:
		b.WriteString("$" + t.Obj().Name()) // of the generic type itself: equal to no type of an interface without type parameters
	default:
		b.WriteString("?" + t.String())
	}
}
