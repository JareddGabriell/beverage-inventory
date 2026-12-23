package app.beverageinventory.data.session

/**
 * Encrypts the stored session. The app uses KeystoreSessionCipher, whose key
 * lives in the Android Keystore.
 *
 * LANDMINE: Robolectric does not emulate the AndroidKeyStore, so the JVM
 * tests use a fake cipher. The real one is checked on a device, through the
 * Maestro sign-in flow (android/maestro/README.md).
 */
interface SessionCipher {
    fun encrypt(plaintext: ByteArray): ByteArray

    /** Throws a GeneralSecurityException when [ciphertext] cannot be decrypted with the current key. */
    fun decrypt(ciphertext: ByteArray): ByteArray
}
