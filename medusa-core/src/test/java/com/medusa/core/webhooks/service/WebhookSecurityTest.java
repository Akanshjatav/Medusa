package com.medusa.core.webhooks.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.util.List;
import org.junit.jupiter.api.Test;

class WebhookSecurityTest {

    private static final String KEY = "a-key-of-at-least-thirty-two-characters";

    @Test
    void signsTheTimeAndBodyWithTheSecret() {
        // The same HMAC computed separately, over "<time>.<body>".
        assertThat(WebhookSigner.sign("whsec_test", 1_700_000_000L, "{\"a\":1}"))
                .isEqualTo("t=1700000000,v1=" + hmac("whsec_test", "1700000000.{\"a\":1}"));
        assertThat(WebhookSigner.sign("whsec_test", 1_700_000_001L, "{\"a\":1}"))
                .isNotEqualTo(WebhookSigner.sign("whsec_test", 1_700_000_000L, "{\"a\":1}"));
        assertThat(WebhookSigner.newSecret()).startsWith("whsec_").hasSize(49)
                .isNotEqualTo(WebhookSigner.newSecret());
    }

    @Test
    void storesSecretsSoOnlyTheSameKeyReadsThem() {
        SecretCipher cipher = new SecretCipher(KEY);
        byte[] stored = cipher.encrypt("whsec_test");

        assertThat(new String(stored)).doesNotContain("whsec_test");
        assertThat(cipher.encrypt("whsec_test")).isNotEqualTo(stored);
        assertThat(new SecretCipher(KEY).decrypt(stored)).isEqualTo("whsec_test");
        assertThatThrownBy(() -> new SecretCipher(KEY + "!").decrypt(stored))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("MEDUSA_WEBHOOK_KEY has changed");
    }

    @Test
    void refusesAddressesInsideTheNetworkOutsideDev() throws Exception {
        AddressGuard guard = new AddressGuard(properties(false, List.of("erp.local.example")));

        assertThat(guard.problem("http://203.0.113.10/hook")).hasValue("It must start with https://.");
        assertThat(guard.problem("https://127.0.0.1/hook").orElseThrow()).contains("inside the network");
        assertThat(guard.problem("https://10.1.2.3/hook").orElseThrow()).contains("allowed-hosts");
        assertThat(guard.problem("https://169.254.169.254/latest").orElseThrow()).contains("inside the network");
        assertThat(guard.problem("https://[::1]/hook").orElseThrow()).contains("inside the network");
        assertThat(guard.problem("https://user:pw@203.0.113.10/hook")).isPresent();
        assertThat(guard.problem("not a url")).isPresent();
        assertThat(guard.problem("https://203.0.113.10/hook")).isEmpty();
        assertThat(guard.problem("https://erp.local.example/hook")).isEmpty();

        assertThat(AddressGuard.isPrivate(InetAddress.getByName("100.64.0.1"))).isTrue();
        assertThat(AddressGuard.isPrivate(InetAddress.getByName("192.168.1.1"))).isTrue();
        assertThat(AddressGuard.isPrivate(InetAddress.getByName("fd00::1"))).isTrue();
        assertThat(AddressGuard.isPrivate(InetAddress.getByName("8.8.8.8"))).isFalse();

        AddressGuard dev = new AddressGuard(properties(true, List.of()));
        assertThat(dev.problem("http://localhost:9000/hook")).isEmpty();
    }

    @Test
    void waitsLongerAfterEachFailedTry() {
        WebhookProperties properties = properties(false, List.of());
        assertThat(properties.waitAfter(1)).hasSeconds(10);
        assertThat(properties.waitAfter(3)).hasSeconds(40);
        assertThat(properties.waitAfter(20)).hasHours(1);
        assertThat(properties.enabled()).isTrue();
        assertThat(new WebhookProperties("short", null, null, null, null, null, null, null, null).enabled()).isFalse();
    }

    private static WebhookProperties properties(boolean allowPrivate, List<String> hosts) {
        return new WebhookProperties(KEY, allowPrivate, hosts, null, null, null, null, null, null);
    }

    private static String hmac(String secret, String text) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(secret.getBytes(), "HmacSHA256"));
            return java.util.HexFormat.of().formatHex(mac.doFinal(text.getBytes()));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
