import go.crypto.aes.newCipher
import go.crypto.cipher.newGCM
import go.encoding.hex.encodeToString

// P-297 (GK-075): the additionalData of AEAD.Seal / Open takes null (Go's nil), like dst.
fun main() {
    val gcm = newGCM(newCipher("0123456789abcdef".encodeToByteArray()))
    val nonce = ByteArray(gcm.nonceSize())
    val sealed = gcm.seal(null, nonce, "secret".encodeToByteArray(), null)
    println(encodeToString(sealed))
    println(gcm.open(null, nonce, sealed, null).decodeToString())
}
