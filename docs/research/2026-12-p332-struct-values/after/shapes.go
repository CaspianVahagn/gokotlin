// Hand-written "after" of ADR-0055: the Go that the proposed rules would generate for ../before/shapes.kt.txt once
// Segment, SingleLineValue and Block are declared `value class` (phase 1), BlockParser.open returns two Go results (phase 3)
// and Row.createdAt holds time.Time by value (phase 4). Everything else is ../before/shapes.go unchanged (the gokotlin output).

package after

import (
	"fmt"
	"time"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// value class Segment(val start: Int, val stop: Int, val padding: Int = 0, val forceNewline: Boolean = false):
// a struct value with value receivers, as upstream's text.Segment.
type Segment struct {
	Start        int
	Stop         int
	Padding      int
	ForceNewline bool
}

func NewSegment(start int, stop int, padding int, forceNewline bool) Segment {
	return Segment{Start: start, Stop: stop, Padding: padding, ForceNewline: forceNewline}
}

func (s Segment) Len() int {
	return s.Stop - s.Start + s.Padding
}

func (s Segment) WithStop(v int) Segment {
	return NewSegment(s.Start, v, s.Padding, false)
}

func (s Segment) TrimRightSpace(source []int8) Segment {
	s_ := s.Stop
	for s_ > s.Start && int(source[s_-1]) == int(int8(int(' '))) {
		s_--
	}
	if s_ == s.Start {
		return NewSegment(s.Start, s.Start, 0, false)
	}
	return NewSegment(s.Start, s_, s.Padding, false)
}

// ArrayList<Segment> is *[]Segment: one array of values.
func Lines(source []int8) *[]Segment {
	out := &[]Segment{}
	start := 0
	_t1 := len(source)
	for i := 0; i < _t1; i++ {
		if int(source[i]) == int(int8(int('\n'))) {
			*out = append(*out, NewSegment(start, i+1, 0, false))
			start = i + 1
		}
	}
	return out
}

func TrimmedLength(source []int8, segs []Segment) int {
	n := 0
	for _, s := range segs {
		n += s.TrimRightSpace(source).Len()
	}
	return n
}

// Segment? is the box *Segment (the rule of every value class, S3-09): rt.Ptr(s) where a value becomes nullable.
func Find(segs []Segment, start int) *Segment {
	for _, s := range segs {
		if s.Start == start {
			return rt.Ptr(s)
		}
	}
	return nil
}

// Not proposed (open question Q812): Segment? as a value with a flag, no box.
type OptSegment struct {
	V  Segment
	Ok bool
}

func FindOpt(segs []Segment, start int) OptSegment {
	for _, s := range segs {
		if s.Start == start {
			return OptSegment{V: s, Ok: true}
		}
	}
	return OptSegment{}
}

type Value interface {
	Size(source []int8) int
}

// value class SingleLineValue(val s: String = "", val start: Int = 0, val stop: Int = 0) : Value
type SingleLineValue struct {
	S     string
	Start int
	Stop  int
}

func NewSingleLineValue(s string, start int, stop int) SingleLineValue {
	return SingleLineValue{S: s, Start: start, Stop: stop}
}

func (s SingleLineValue) Size(source []int8) int {
	if s.Start == 0 && s.Stop == 0 {
		return len(s.S)
	}
	return s.Stop - s.Start
}

func (s SingleLineValue) WithStop(stop int) SingleLineValue {
	return NewSingleLineValue("", s.Start, stop)
}

type Node interface {
	Kind() int
}

// The value is inside the node, as upstream's ast.Text.
type Text struct {
	Value SingleLineValue
}

func NewText(value SingleLineValue) *Text {
	return &Text{Value: value}
}

func (t *Text) Kind() int {
	return 1
}

type Paragraph struct {
	Pos int
}

func NewParagraph(pos int) *Paragraph {
	return &Paragraph{Pos: pos}
}

func (p *Paragraph) Kind() int {
	return 2
}

func TextRuns(n int) *[]*Text {
	out := &[]*Text{}
	for i := 0; i < n; i++ {
		t := NewText(NewSingleLineValue("", i*10+1, i*10+2))
		t.Value = t.Value.WithStop(i*10 + 4)
		t.Value = t.Value.WithStop(i*10 + 6)
		*out = append(*out, t)
	}
	return out
}

func SizeOf(v Value, source []int8) int {
	return v.Size(source)
}

// The value given where Kotlin expects the interface: Go copies it into the interface (an allocation unless the
// conversion stays on the stack).
func TotalSize(texts []*Text, source []int8) int {
	n := 0
	for _, t := range texts {
		n += SizeOf(t.Value, source)
	}
	return n
}

type State int

const (
	StateNoChildren State = iota
	StateHasChildren
)

var StateEntries = []State{StateNoChildren, StateHasChildren}

var stateNames = [...]string{"NoChildren", "HasChildren"}

func (s State) String() string {
	return stateNames[s]
}

// fun open(line: Segment, source: ByteArray): Pair<Node, State>?: two Go results; null is a nil first result (the first
// component is a non-null interface, so nil is free to mean "no pair", upstream's `(nil, NoChildren)`).
type BlockParser interface {
	Open(line Segment, source []int8) (Node, State)
}

type ParagraphParser struct {
	node Node
}

func NewParagraphParser(node Node) *ParagraphParser {
	return &ParagraphParser{node: node}
}

func (p *ParagraphParser) Open(line Segment, source []int8) (Node, State) {
	if line.Len() <= 1 {
		return nil, 0
	}
	return p.node, StateNoChildren
}

// value class Block(val node: Node, val parser: BlockParser): ArrayList<Block> is *[]Block.
type Block struct {
	Node   Node
	Parser BlockParser
}

func NewBlock(node Node, parser BlockParser) Block {
	return Block{Node: node, Parser: parser}
}

// val (node, state) = bp.open(line, source) ?: continue
func OpenBlocks(segs []Segment, source []int8, bp BlockParser, opened *[]Block) int {
	kinds := 0
	for _, line := range segs {
		node, state := bp.Open(line, source)
		if node == nil {
			continue
		}
		if state == StateHasChildren {
			kinds++
		}
		kinds += node.Kind()
		*opened = append(*opened, NewBlock(node, bp))
	}
	return kinds
}

// Q790: time.Time held by value (phase 4).
type Row struct {
	Id        int
	CreatedAt time.Time
}

func NewRow(id int, createdAt time.Time) *Row {
	return &Row{Id: id, CreatedAt: createdAt}
}

func Rows(n int) *[]*Row {
	out := &[]*Row{}
	for i := 0; i < n; i++ {
		*out = append(*out, NewRow(i, time.Unix(1700000000+int64(i), 0)))
	}
	return out
}

func Main() {
	defer rt.Uncaught()
	source := rt.EncodeToByteArray(`alpha
beta

gamma
`)
	segs := Lines(source)
	fmt.Println(TrimmedLength(source, *segs))
	_t1 := Find(*segs, 8)
	var _t2 *int
	if _t1 != nil {
		_t2 = rt.Ptr(_t1.Len())
	}
	fmt.Println(rt.Str(_t2))
	texts := TextRuns(3)
	fmt.Println(TotalSize(*texts, source))
	opened := &[]Block{}
	fmt.Println(OpenBlocks(*segs, source, NewParagraphParser(NewParagraph(0)), opened))
	fmt.Println(len(*opened))
	fmt.Println((*Rows(2))[1].CreatedAt.Unix())
}
