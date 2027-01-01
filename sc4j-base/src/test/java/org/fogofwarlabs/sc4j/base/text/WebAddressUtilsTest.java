package org.fogofwarlabs.sc4j.base.text;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests which web addresses a mod may open.
 */
final class WebAddressUtilsTest {
    @ParameterizedTest
    @ValueSource(strings = {"https://example.com", "HTTP://example.com:8080/a?b=c#d", "https://[::1]/x", "https://192.0.2.1/"})
    void parse_should_take_addresses_of_a_host(@NotNull String address) {
        Assertions.assertEquals(address, WebAddressUtils.parse(address).toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "example.com", "//example.com", "https:", "https:///x", "https://", "https:example.com", "file:///C:/Windows/win.ini",
            "javascript:alert(1)", "ms-settings:privacy", "ftp://example.com", "https://example.com@other.net", "https://user:word@other.net",
            "https://@other.net", "https://example.com/a b", "https://example.com/\"&calc", "https://example.com\\@other.net",
            " https://example.com", "https://example.com\n"
    })
    void parse_should_refuse_other_texts(@NotNull String address) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> WebAddressUtils.parse(address));
    }
}
