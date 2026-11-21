package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.sensor.googlehealth.GoogleHealthTokenCipher;
import com.repocare.backend.sensor.medtronic.MedtronicSessionCodec.OnboardingContext;
import com.repocare.backend.sensor.medtronic.MedtronicSessionCodec.SessionEnvelope;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class MedtronicSessionCodecTests {

    private final MedtronicSessionCodec codec = MedtronicTestSupport.codec();

    @Test
    void sealsAndOpensTheCompleteSessionWithUsernameAndRegion() {
        CareLinkSession session = MedtronicTestSupport.session("A");
        EncryptedValue sealed = codec.sealSession("uid-a", MedtronicTestSupport.envelope("carelink.user", session));

        SessionEnvelope opened = codec.openSession("uid-a", sealed);

        assertThat(opened.session().accessToken()).isEqualTo("access-A");
        assertThat(opened.session().refreshToken()).isEqualTo("refresh-A");
        assertThat(opened.session().clientId()).isEqualTo("synthetic-client");
        assertThat(opened.session().tokenUrl()).isEqualTo("https://carelink-login.minimed.eu/oauth/token");
        assertThat(opened.session().scope()).isEqualTo("openid offline_access");
        assertThat(opened.session().audience()).isEqualTo("synthetic-audience");
        assertThat(opened.username()).isEqualTo("carelink.user");
        assertThat(opened.region()).isEqualTo("EU");
        assertThat(opened.countryCode()).isEqualTo("sa");
    }

    @Test
    void ciphertextRevealsNoTokenOrUsername() {
        EncryptedValue sealed = codec.sealSession("uid-a",
                MedtronicTestSupport.envelope("carelink.user", MedtronicTestSupport.session("A")));
        String stored = sealed.keyId() + sealed.iv() + sealed.ciphertext()
                + new String(Base64.getDecoder().decode(sealed.ciphertext()));

        assertThat(stored).doesNotContain("access-A", "refresh-A", "carelink.user", "synthetic-client");
        assertThat(sealed.keyId()).isEqualTo("m1");
        assertThat(sealed.toString()).doesNotContain("access-A");
    }

    @Test
    void aSealedSessionCannotBeOpenedForAnotherUser() {
        EncryptedValue sealed = codec.sealSession("uid-a",
                MedtronicTestSupport.envelope("carelink.user", MedtronicTestSupport.session("A")));

        assertThatThrownBy(() -> codec.openSession("uid-b", sealed)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void ciphertextsAreBoundToTheirPurpose() {
        EncryptedValue verifier = codec.sealVerifier("uid-a", "v".repeat(64));
        EncryptedValue context = codec.sealContext("uid-a", new OnboardingContext("carelink.user", "EU", "sa"));

        assertThatThrownBy(() -> codec.openSession("uid-a", verifier)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> codec.openVerifier("uid-a", context)).isInstanceOf(IllegalStateException.class);
        assertThat(codec.openVerifier("uid-a", verifier)).isEqualTo("v".repeat(64));
        assertThat(codec.openContext("uid-a", context).username()).isEqualTo("carelink.user");
    }

    @Test
    void tamperedCiphertextIsRejected() {
        EncryptedValue sealed = codec.sealSession("uid-a",
                MedtronicTestSupport.envelope("carelink.user", MedtronicTestSupport.session("A")));
        byte[] bytes = Base64.getDecoder().decode(sealed.ciphertext());
        bytes[0] ^= 1;
        EncryptedValue tampered = new EncryptedValue(sealed.keyId(), sealed.iv(),
                Base64.getEncoder().encodeToString(bytes));

        assertThatThrownBy(() -> codec.openSession("uid-a", tampered)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anIncompleteSessionIsNeverStored() {
        CareLinkSession noRefresh = new CareLinkSession("access", null, "client", "https://x.minimed.eu/t", null,
                null);

        assertThatThrownBy(() -> codec.sealSession("uid-a", MedtronicTestSupport.envelope("u", noRefresh)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void keyRotationKeepsOldSessionsReadableAndFlagsThem() {
        MedtronicSessionCodec old = MedtronicTestSupport.codec(MedtronicTestSupport.KEY_ONE, "m1");
        MedtronicSessionCodec rotated = MedtronicTestSupport.codec(
                MedtronicTestSupport.KEY_ONE + "," + MedtronicTestSupport.KEY_TWO, "m2");
        EncryptedValue sealedWithOld = old.sealSession("uid-a",
                MedtronicTestSupport.envelope("carelink.user", MedtronicTestSupport.session("A")));

        assertThat(rotated.openSession("uid-a", sealedWithOld).session().refreshToken()).isEqualTo("refresh-A");
        assertThat(rotated.needsRotation(sealedWithOld)).isTrue();
        assertThat(rotated.needsRotation(rotated.sealSession("uid-a",
                MedtronicTestSupport.envelope("u", MedtronicTestSupport.session("B"))))).isFalse();
    }

    @Test
    void medtronicKeysAreIndependentOfGoogleHealthKeys() {
        EncryptedValue sealed = codec.sealSession("uid-a",
                MedtronicTestSupport.envelope("carelink.user", MedtronicTestSupport.session("A")));
        // A Google Health cipher with its own key under the SAME key id cannot read Medtronic data.
        GoogleHealthTokenCipher googleHealth = new GoogleHealthTokenCipher(
                "m1:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=", "m1", new SecureRandom());

        assertThatThrownBy(() -> googleHealth.decrypt(sealed, MedtronicSessionCodec.sessionAssociatedData("uid-a")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cipherRefusesBadKeyConfiguration() {
        assertThatThrownBy(() -> new MedtronicSessionCipher("", "m1", new SecureRandom()))
                .hasMessageContaining("REPOCARE_MEDTRONIC_TOKEN_KEYS");
        assertThatThrownBy(() -> new MedtronicSessionCipher(MedtronicTestSupport.KEY_ONE, "nope", new SecureRandom()))
                .hasMessageContaining("REPOCARE_MEDTRONIC_TOKEN_ACTIVE_KEY_ID");
        assertThatThrownBy(() -> new MedtronicSessionCipher("m1:AAEC", "m1", new SecureRandom()))
                .hasMessageContaining("32 bytes");
    }

    @Test
    void secretRecordsNeverPrintTheirContents() {
        CareLinkSession session = MedtronicTestSupport.session("A");
        assertThat(session.toString()).doesNotContain("access-A", "refresh-A");
        assertThat(MedtronicTestSupport.envelope("carelink.user", session).toString())
                .doesNotContain("carelink.user", "access-A");
        assertThat(new OnboardingContext("carelink.user", "EU", "sa").toString()).doesNotContain("carelink.user");
    }
}
