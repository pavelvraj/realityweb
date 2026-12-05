package cz.realityweb.app;

import cz.realityweb.app.auth.TotpService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TotpServiceTest {
    private final TotpService service = new TotpService();

    @Test
    void createsAuthenticatorSecretAndProvisioningUri() {
        String secret = service.newSecret();
        assertEquals(32, secret.length());
        assertTrue(secret.matches("[A-Z2-7]+"));
        assertTrue(service.provisioningUri("admin", secret).startsWith("otpauth://totp/RealityWeb%3Aadmin"));
    }

    @Test
    void rejectsMalformedCodes() {
        assertFalse(service.verify(service.newSecret(), "12345"));
        assertFalse(service.verify(service.newSecret(), "12345x"));
    }
}
