package kotlin.enums

/**
 * The type of `Color.entries` (S3-04): a read-only list of the entries in ordinal order. The frontend synthesizes the property when this
 * class exists; the backend maps the type to the Go slice `[]Color` (a package variable), so no member needs a body here.
 */
public interface EnumEntries<E : Enum<E>> : List<E>
