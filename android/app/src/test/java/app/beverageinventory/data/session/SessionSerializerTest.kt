package app.beverageinventory.data.session

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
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
    fun theFileHoldsNoTokenOrUsernameInPlainText() = runTest {
        val session = SessionFakes.session()

        val stored = write(session).decodeToString()

        assertThat(session.refreshToken in stored).isFalse()
        assertThat(session.accessToken in stored).isFalse()
        assertThat(session.username in stored).isFalse()
    }

    /** A build from before #122 stored the name. The session stays, and its next refresh brings the username. */
    @Test
    fun aSessionOfAnOlderBuildIsReadWithoutAUsername() = runTest {
        val access = SessionFakes.secret()
        val refresh = SessionFakes.secret()
        val older = XorCipher().encrypt(
            (
                """{"accessToken":"$access","refreshToken":"$refresh","refreshExpiresAtEpochSecond":1776081600,""" +
                    """"userId":"$USER_ID","name":"Ana Souza","role":"manager"}"""
                ).encodeToByteArray(),
        )

        val session = serializer.readFrom(ByteArrayInputStream(older))

        assertThat(session).isEqualTo(Session(access, refresh, 1_776_081_600, USER_ID, username = "", role = "manager"))
        assertThat(session?.usernameOf(UUID.fromString(USER_ID))).isNull()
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

    private companion object {
        const val USER_ID = "8f1c2a7e-3b4d-4e5f-9a6b-7c8d9e0f1a2b"
    }
}
