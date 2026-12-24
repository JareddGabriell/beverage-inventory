package app.beverageinventory.data.session

import androidx.datastore.core.Serializer
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.ProviderException
import kotlinx.serialization.json.Json

/**
 * Writes the session to its DataStore file as JSON encrypted by [cipher]; no
 * session is an empty file. A file that cannot be decrypted (the Keystore key
 * is gone, or the Keystore fails) or decoded reads as no session: the user
 * signs in again.
 */
class SessionSerializer(private val cipher: SessionCipher, private val json: Json) : Serializer<Session?> {

    override val defaultValue: Session? = null

    override suspend fun readFrom(input: InputStream): Session? {
        val stored = input.readBytes()
        if (stored.isEmpty()) return null
        return try {
            json.decodeFromString(Session.serializer(), cipher.decrypt(stored).decodeToString())
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: ProviderException) {
            null
        } catch (_: IllegalArgumentException) {
            // kotlinx.serialization's SerializationException is an IllegalArgumentException.
            null
        }
    }

    override suspend fun writeTo(t: Session?, output: OutputStream) {
        if (t != null) output.write(cipher.encrypt(json.encodeToString(Session.serializer(), t).encodeToByteArray()))
    }
}
