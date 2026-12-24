package app.beverageinventory.data.session

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** The stored form of the session: JSON, encrypted by the cipher. */
class SessionSerializerTest {

    private val serializer = SessionSerializer(XorCipher(), SessionFakes.json)

    @Test
    fun aWrittenSessionReadsBackTheSame() = runTest {
        val session = SessionFakes.session()

        assertThat(serializer.readFrom(ByteArrayInputStream(write(session)))).isEqualTo(session)
    }

    @Test
    fun theFileHoldsNoTokenOrNameInPlainText() = runTest {
        val session = SessionFakes.session()

        val stored = write(session).decodeToString()

        assertThat(session.refreshToken in stored).isFalse()
        assertThat(session.accessToken in stored).isFalse()
        assertThat(session.name in stored).isFalse()
    }

    @Test
    fun anEmptyFileIsNoSession() = runTest {
        assertThat(serializer.readFrom(ByteArrayInputStream(ByteArray(0)))).isNull()
    }

    @Test
    fun aSessionTheKeyCannotDecryptIsNoSession() = runTest {
        val stored = write(SessionFakes.session())

        val read = SessionSerializer(LostKeyCipher(), SessionFakes.json).readFrom(ByteArrayInputStream(stored))

        assertThat(read).isNull()
    }

    @Test
    fun aSessionTheKeystoreFailsToDecryptIsNoSession() = runTest {
        val stored = write(SessionFakes.session())

        val read = SessionSerializer(FailingKeystoreCipher(), SessionFakes.json).readFrom(ByteArrayInputStream(stored))

        assertThat(read).isNull()
    }

    @Test
    fun aDecryptedFileThatIsNoSessionIsNoSession() = runTest {
        val notASession = XorCipher().encrypt("""{"userId":"x"}""".encodeToByteArray())

        assertThat(serializer.readFrom(ByteArrayInputStream(notASession))).isNull()
    }

    private suspend fun write(session: Session): ByteArray =
        ByteArrayOutputStream().also { serializer.writeTo(session, it) }.toByteArray()
}
