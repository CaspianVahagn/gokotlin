package grapheme

import "unicode/utf8"

// class is what the rules know of a character: its Grapheme_Cluster_Break, the Indic_Conjunct_Break of a consonant and of the marks that link two
// of them, and Extended_Pictographic. The three properties overlap in no other way, so one value holds them (the generator of tables.go checks it).
type class uint32

const (
	other        class = iota
	control            // GB4: also U+2028 and the like, and a byte that is not valid UTF-8
	cr                 // GB3
	lf                 // GB3
	extend             // GB9: combining marks, skin tones
	nonJoiner          // U+200C, an extend that ends an Indic conjunct
	linker             // an extend that joins two consonants, a virama
	zwj                // U+200D
	spacingMark        // GB9a
	prepend            // GB9b
	consonant          // GB9c
	pictographic       // GB11
	regional           // GB12, GB13: half of a flag
	hangulL            // GB6
	hangulV            // GB7
	hangulT            // GB8
	hangulLV
	hangulLVT
	hangulSyllable // in the table only: hangulLV or hangulLVT, see classOf
)

// state is what the rules have to know of a cluster to decide about the character after it.
type state uint8

const (
	atAny        state = iota // only a mark can follow
	atBreak                   // nothing follows: behind a control character or a broken byte
	atCR                      // LF follows
	atPrepend                 // everything but a control character follows
	atConsonant               // a consonant and its marks, none of them a linker
	atLinker                  // a consonant and its marks, one of them a linker: a consonant follows
	atPicture                 // a pictograph and its marks
	atPictureZWJ              // the same and U+200D: a pictograph follows
	atRegional                // half a flag: the other half follows
	atL                       // Hangul
	atV
	atT
)

// begin is the state behind a character of class c that starts a cluster.
func begin(c class) state {
	switch c {
	case control, lf:
		return atBreak
	case cr:
		return atCR
	case prepend:
		return atPrepend
	case consonant:
		return atConsonant
	case pictographic:
		return atPicture
	case regional:
		return atRegional
	case hangulL:
		return atL
	case hangulV, hangulLV:
		return atV
	case hangulT, hangulLVT:
		return atT
	}
	return atAny
}

// join tells whether a character of class c belongs to the cluster in front of it, and the state behind it if so (the rules GB3 to GB999 of UAX #29).
func join(at state, c class) (state, bool) {
	switch at {
	case atBreak:
		return atBreak, false
	case atCR:
		return atBreak, c == lf
	}
	switch c {
	case control, cr, lf: // GB5
		return atBreak, false
	case extend: // GB9
		switch at {
		case atConsonant, atLinker, atPicture:
			return at, true
		}
		return atAny, true
	case nonJoiner:
		if at == atPicture {
			return at, true
		}
		return atAny, true
	case linker:
		switch at {
		case atConsonant, atLinker:
			return atLinker, true
		case atPicture:
			return at, true
		}
		return atAny, true
	case zwj:
		switch at {
		case atConsonant, atLinker:
			return at, true
		case atPicture:
			return atPictureZWJ, true
		}
		return atAny, true
	case spacingMark: // GB9a
		return atAny, true
	}
	switch at {
	case atPrepend: // GB9b
		return begin(c), true
	case atLinker: // GB9c
		return atConsonant, c == consonant
	case atPictureZWJ: // GB11
		return atPicture, c == pictographic
	case atRegional: // GB12, GB13
		return atAny, c == regional
	case atL: // GB6
		return begin(c), c == hangulL || c == hangulV || c == hangulLV || c == hangulLVT
	case atV: // GB7
		return begin(c), c == hangulV || c == hangulT
	case atT: // GB8
		return atT, c == hangulT
	}
	return atAny, false
}

// mayJoin is false when a character of class b never belongs to the cluster of the character of class a in front of it, whatever is in front of a.
func mayJoin(a, b class) bool {
	switch a {
	case extend, linker, zwj:
		if b == consonant || a == zwj && b == pictographic {
			return true
		}
	}
	_, joined := join(begin(a), b)
	return joined
}

// first is the class and the length of the first character of s, which is not empty.
func first(s string) (class, int) {
	if s[0] < utf8.RuneSelf {
		return asciiClass(s[0]), 1
	}
	r, width := utf8.DecodeRuneInString(s)
	if width == 1 { // a byte that is not valid UTF-8; the text U+FFFD has 3
		return control, 1
	}
	return classOf(r), width
}

// last is the class and the length of the last character of s, which is not empty.
func last(s string) (class, int) {
	if b := s[len(s)-1]; b < utf8.RuneSelf {
		return asciiClass(b), 1
	}
	r, width := utf8.DecodeLastRuneInString(s)
	if width == 1 {
		return control, 1
	}
	return classOf(r), width
}

func asciiClass(b byte) class {
	switch {
	case b == '\r':
		return cr
	case b == '\n':
		return lf
	case b < ' ' || b == 0x7f:
		return control
	}
	return other
}

// classOf is the class of a character: that of the last run in classStarts that starts at or before r.
func classOf(r rune) class {
	key := class(r)<<8 | 0xff
	low, high := 0, len(classStarts) // the run is in low .. high-1
	for high-low > 1 {
		middle := int(uint(low+high) / 2)
		if classStarts[middle] <= key {
			low = middle
		} else {
			high = middle
		}
	}
	c := classStarts[low] & 0xff
	if c == hangulSyllable { // in the order of Unicode every 28th one has no T
		if (r-0xAC00)%28 == 0 {
			return hangulLV
		}
		return hangulLVT
	}
	return c
}
