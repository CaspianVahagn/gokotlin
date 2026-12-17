package outparams

// Curated is source 1: the standard library out-parameters, keyed like
// bind.nonNull ("<import path>.<Func>.<param>", "<import path>.<Type>.<Method>.<param>").
// An entry is trusted without looking at the body, and a call that passes a
// value on to it is write evidence for the caller (body analysis, source 2).
//
// The list holds every `any` / `...any` parameter of the standard library
// that a Go caller must pass a pointer to (or, for binary, a pointer or a
// slice) so that Go writes into it. Body analysis finds all but the ones
// marked "body: miss" itself (see the research note).
var Curated = []string{
	"database/sql.Row.Scan.dest",
	"database/sql.Rows.Scan.dest",
	"encoding/asn1.Unmarshal.val",
	"encoding/asn1.UnmarshalWithParams.val",
	"encoding/binary.Decode.data",
	"encoding/binary.Read.data",
	"encoding/gob.Decoder.Decode.e",
	"encoding/json.Decoder.Decode.v",
	"encoding/json.Unmarshal.v",
	"encoding/xml.Decoder.Decode.v",
	"encoding/xml.Decoder.DecodeElement.v",
	"encoding/xml.Unmarshal.v",
	"errors.As.target",
	"fmt.Fscan.a",
	"fmt.Fscanf.a",
	"fmt.Fscanln.a",
	"fmt.Scan.a",
	"fmt.Scanf.a",
	"fmt.Scanln.a",
	"fmt.Sscan.a",
	"fmt.Sscanf.a",
	"fmt.Sscanln.a",
	"net/rpc.Client.Call.reply", // body: miss (the codec is an interface)
	"net/rpc.Client.Go.reply",   // body: miss (the reply is decoded in another goroutine through the codec)
}
