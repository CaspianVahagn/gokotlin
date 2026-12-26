// Package model defines the gokt-bind JSON schema v1 (docs/spec/06-go-interop.md#bind-json-schema-v1).
//
// All collections are slices (never maps) so encoding/json emits a fixed key
// order; builders sort members by name. Struct fields keep declaration order
// because layout is semantically relevant for positional literals.
package model

// SchemaVersion is bumped on every incompatible change of the structs below.
const SchemaVersion = 1

// Package describes the exported API of one Go package.
type Package struct {
	SchemaVersion int    `json:"schemaVersion"`
	Path          string `json:"path"`
	Name          string `json:"name"`
	// Module is the module path ("std" for the standard library).
	Module        string `json:"module"`
	ModuleVersion string `json:"moduleVersion"`
	// GoVersion is the toolchain language version, major.minor only ("go1.27").
	GoVersion string  `json:"goVersion"`
	Types     []Type  `json:"types"`
	Funcs     []Func  `json:"funcs"`
	Values    []Value `json:"values"`
	// Hidden are the packages of the types that Go code elsewhere cannot write under
	// their own name and that this package exports an alias of (P-660), sorted by path.
	Hidden []HiddenPackage `json:"hidden,omitempty"`
}

// HiddenPackage describes the types of one package that an exported alias of the
// bound package names although the package is internal or the type is not exported
// (`type ImageBuf = image.ImageBuf` of gg/internal/image, `type Own = own`).
type HiddenPackage struct {
	Path string `json:"path"`
	Name string `json:"name"`
	// Types are the named types as Package.Types has them, sorted by name. No generic
	// type is among them: an alias may order its type parameters differently.
	Types []Type `json:"types"`
}

// Type is an exported type declaration.
type Type struct {
	Name string `json:"name"`
	// Kind is struct|interface|named|alias.
	Kind string `json:"kind"`
	// Underlying is the underlying type (named), the aliased type (alias) or
	// the interface structure without methods (interface: embeds/unions only).
	// Omitted for struct (see Fields).
	Underlying *TypeRef    `json:"underlying,omitempty"`
	Doc        string      `json:"doc,omitempty"`
	TypeParams []TypeParam `json:"typeParams,omitempty"`
	// Fields are the exported fields of a struct in declaration order.
	Fields []Field `json:"fields,omitempty"`
	// Methods are the declared (not promoted) exported methods sorted by name;
	// for interfaces the full exported method set including embedded methods.
	Methods    []Method     `json:"methods,omitempty"`
	Implements []Implements `json:"implements,omitempty"`
	// ImplementedBy (interfaces only) lists the exported named types of
	// the packages that this package imports directly that satisfy the interface
	// (non-struct types by their value method set, structs by the method set of
	// their pointer, P-75) (`os.Signal` is implemented by `syscall.Signal`):
	// those packages cannot name the interface, so their own Implements data
	// does not have it (P-66).
	ImplementedBy []string `json:"implementedBy,omitempty"`
	// MethodSet is the method set of the type as a Kotlin value has it (of *T for a
	// struct), one line of text per method, sorted; the text is the identity of the
	// method in Go (P-540). A type satisfies an interface of any package when it has
	// all lines of the interface's MethodSet: packages that do not import each other
	// are compared by the stub generator. Absent for a constraint and a generic interface.
	MethodSet []string `json:"methodSet,omitempty"`
}

// Field is a struct field.
type Field struct {
	Name     string  `json:"name"`
	Type     TypeRef `json:"type"`
	Embedded bool    `json:"embedded"`
	Tag      string  `json:"tag,omitempty"`
}

// Method is a method of a named type or interface, also used for interface
// literals inside a TypeRef.
type Method struct {
	Name        string `json:"name"`
	PointerRecv bool   `json:"pointerRecv"`
	Variadic    bool   `json:"variadic"`
	Doc         string `json:"doc,omitempty"`
	// TypeParams are the type parameters of the method itself (Go 1.27:
	// `func (r *Rand) N[Int intType](n Int) Int`), not those of its receiver.
	TypeParams []TypeParam `json:"typeParams,omitempty"`
	Params     []Param     `json:"params,omitempty"`
	Results    []Param     `json:"results,omitempty"`
}

// Func is an exported package-level function.
type Func struct {
	Name       string      `json:"name"`
	Variadic   bool        `json:"variadic"`
	Doc        string      `json:"doc,omitempty"`
	TypeParams []TypeParam `json:"typeParams,omitempty"`
	Params     []Param     `json:"params,omitempty"`
	Results    []Param     `json:"results,omitempty"`
}

// Param is a parameter or result. If the callable is variadic the last param
// type is the slice type []T (as in go/types), not T.
type Param struct {
	Name string  `json:"name"`
	Type TypeRef `json:"type"`
}

// TypeParam is a type parameter with its constraint.
type TypeParam struct {
	Name       string  `json:"name"`
	Constraint TypeRef `json:"constraint"`
}

// Implements records an in-scope interface satisfied by a named type.
type Implements struct {
	// Iface is "<import path>.<Name>", e.g. "io.Writer", "net/http.Handler".
	Iface string `json:"iface"`
	// ViaPointer is true when only *T (not T) satisfies Iface.
	ViaPointer bool `json:"viaPointer"`
}

// Value is an exported const or var.
type Value struct {
	Name       string  `json:"name"`
	Kind       string  `json:"kind"` // const|var
	Type       TypeRef `json:"type"`
	ConstValue string  `json:"constValue,omitempty"`
	Doc        string  `json:"doc,omitempty"`
}

// Term is one element of a union in a constraint interface.
type Term struct {
	Tilde bool    `json:"tilde"`
	Type  TypeRef `json:"type"`
}

// TypeRef is a recursive type reference. Kind is one of
// basic|named|pointer|slice|array|map|chan|func|interface|struct|typeparam;
// which other keys are set depends on Kind.
type TypeRef struct {
	Kind string `json:"kind"`
	// Name: basic ("int", "unsafe.Pointer", "untyped int"), named, typeparam.
	Name string `json:"name,omitempty"`
	// Pkg: import path of a named type; empty for universe types (error, any).
	Pkg string `json:"pkg,omitempty"`
	// PkgName: package clause name of Pkg, only when it differs from the last
	// element of the import path (a major-version element "v2" is skipped):
	// "charm.land/bubbletea/v2" is "tea", "gopkg.in/yaml.v3" is "yaml" (P-103).
	PkgName string `json:"pkgName,omitempty"`
	// Args: type arguments of an instantiated named type.
	Args []TypeRef `json:"args,omitempty"`
	// Elem: pointer, slice, array, chan element; map value.
	Elem *TypeRef `json:"elem,omitempty"`
	Key  *TypeRef `json:"key,omitempty"`
	Len  *int64   `json:"len,omitempty"`
	// Dir: chan direction both|send|recv.
	Dir      string  `json:"dir,omitempty"`
	Variadic bool    `json:"variadic,omitempty"`
	Params   []Param `json:"params,omitempty"`
	Results  []Param `json:"results,omitempty"`
	// Fields: exported fields of a struct literal type.
	Fields []Field `json:"fields,omitempty"`
	// Methods: exported method set of an interface literal.
	Methods []Method `json:"methods,omitempty"`
	// Embeds: embedded (non-union) types of an interface, e.g. io.Reader, comparable.
	Embeds []TypeRef `json:"embeds,omitempty"`
	// Unions: one entry per embedded union/type-set element of a constraint
	// interface (a plain "int" element is a single non-tilde term).
	Unions [][]Term `json:"unions,omitempty"`
	// Sealed: interface has unexported methods (only its package can implement it).
	Sealed bool `json:"sealed,omitempty"`
}
