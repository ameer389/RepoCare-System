package com.repocare.backend.sensor.googlehealth;

import static com.repocare.backend.sensor.googlehealth.GoogleHealthTestSupport.KEY_ONE;
import static com.repocare.backend.sensor.googlehealth.GoogleHealthTestSupport.KEY_TWO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.EncryptedValue;
import java.security.SecureRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class GoogleHealthTokenCipherTests {

    private final GoogleHealthTokenCipher cipher = new GoogleHealthTokenCipher(KEY_ONE, "k1", new SecureRandom());

    @Test
    void encryptsAndDecryptsWithoutStoringPlaintext() {
        EncryptedValue encrypted = cipher.encrypt("1//refresh-token", "uid-1:GOOGLE_HEALTH");

        assertThat(encrypted.keyId()).isEqualTo("k1");
        assertThat(encrypted.ciphertext()).doesNotContain("refresh");
        assertThat(cipher.decrypt(encrypted, "uid-1:GOOGLE_HEALTH")).isEqualTo("1//refresh-token");
    }

    @Test
    void usesFreshIvForEveryEncryption() {
        EncryptedValue first = cipher.encrypt("same", "aad");
        EncryptedValue second = cipher.encrypt("same", "aad");

        assertThat(first.iv()).isNotEqualTo(second.iv());
        assertThat(first.ciphertext()).isNotEqualTo(second.ciphertext());
    }

    @Test
    void ciphertextCannotBeMovedToAnotherUser() {
        EncryptedValue encrypted = cipher.encrypt("token", "uid-1:GOOGLE_HEALTH");

        assertThatThrownBy(() -> cipher.decrypt(encrypted, "uid-2:GOOGLE_HEALTH"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Unable to decrypt provider secret.");
    }

    @Test
    void tamperedCiphertextIsRejected() {
        EncryptedValue encrypted = cipher.encrypt("token", "aad");
        String original = encrypted.ciphertext();
        // Always change the first character; replacing it with a fixed "A" was a no-op ~1/64 of the time.
        char replacement = original.charAt(0) == 'A' ? 'B' : 'A';
        EncryptedValue tampered = new EncryptedValue("k1", encrypted.iv(), replacement + original.substring(1));
        assertThat(tampered.ciphertext()).isNotEqualTo(original);

        assertThatThrownBy(() -> cipher.decrypt(tampered, "aad")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rotationKeepsOldKeysReadableAndFlagsThemForReEncryption() {
        GoogleHealthTokenCipher rotated = new GoogleHealthTokenCipher(KEY_ONE + "," + KEY_TWO, "k2", new SecureRandom());
        EncryptedValue old = cipher.encrypt("token", "aad");

        assertThat(rotated.decrypt(old, "aad")).isEqualTo("token");
        assertThat(rotated.needsRotation(old)).isTrue();
        assertThat(rotated.encrypt("token", "aad").keyId()).isEqualTo("k2");
    }

    // ---- GH-4 -----------------------------------------------------------------------------------------------------------

    @Test
    void unknownMissingOrWrongKeyIsKeyUnavailableCarryingOnlyTheKeyId() {
        EncryptedValue valid = cipher.encrypt("token", "aad");

        assertThatThrownBy(() -> cipher.decrypt(new EncryptedValue("k2", valid.iv(), valid.ciphertext()), "aad"))
                .isInstanceOfSatisfying(GoogleHealthTokenKeyUnavailableException.class, exception -> {
                    assertThat(exception.keyId()).isEqualTo("k2");
                    assertThat(exception.getMessage()).doesNotContain(valid.ciphertext()).doesNotContain("AAEC");
                });
        assertThatThrownBy(() -> cipher.decrypt(new EncryptedValue(null, valid.iv(), valid.ciphertext()), "aad"))
                .isInstanceOfSatisfying(GoogleHealthTokenKeyUnavailableException.class,
                        exception -> assertThat(exception.keyId()).isNull());
        assertThatThrownBy(() -> cipher.decrypt(null, "aad"))
                .isInstanceOf(GoogleHealthTokenKeyUnavailableException.class);
        // A different key under the same id (the "last entry wins" case) fails the same way.
        GoogleHealthTokenCipher otherKeyUnderK1 = new GoogleHealthTokenCipher(
                "k1:" + KEY_TWO.substring(3), "k1", new SecureRandom());
        assertThatThrownBy(() -> otherKeyUnderK1.decrypt(valid, "aad"))
                .isInstanceOfSatisfying(GoogleHealthTokenKeyUnavailableException.class,
                        exception -> assertThat(exception.keyId()).isEqualTo("k1"));
    }

    @Test
    void duplicateKeyIdLogsAnErrorWithTheIdOnlyAndStartsWithTheSameKeysAsBefore(CapturedOutput output) {
        String duplicateK1 = "k1:" + KEY_TWO.substring(3);
        EncryptedValue withLastEntry = new GoogleHealthTokenCipher(duplicateK1, "k1", new SecureRandom())
                .encrypt("token", "aad");

        GoogleHealthTokenCipher started = new GoogleHealthTokenCipher(KEY_ONE + "," + duplicateK1, "k1",
                new SecureRandom());

        // Behaviour unchanged: the last entry is used and the active key id is the same.
        assertThat(started.decrypt(withLastEntry, "aad")).isEqualTo("token");
        assertThat(started.encrypt("token", "aad").keyId()).isEqualTo("k1");
        assertThat(output.getOut()).contains("ERROR").contains("lists key id k1 more than once")
                .doesNotContain(KEY_ONE.substring(3)).doesNotContain(KEY_TWO.substring(3));
    }

    @Test
    void rejectsMissingShortOrUnknownActiveKeys() {
        assertThatThrownBy(() -> new GoogleHealthTokenCipher("", "k1", new SecureRandom()))
                .hasMessageContaining("REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS");
        assertThatThrownBy(() -> new GoogleHealthTokenCipher("k1:AAEC", "k1", new SecureRandom()))
                .hasMessageContaining("32 bytes");
        assertThatThrownBy(() -> new GoogleHealthTokenCipher(KEY_ONE, "k9", new SecureRandom()))
                .hasMessageContaining("ACTIVE_KEY_ID");
    }
}
