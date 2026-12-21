package com.travelmind.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ImageSnifferTest {
    @Test
    void detectsRealImagesOnly() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0};
        byte[] webp = "RIFF0000WEBPVP8 ".getBytes(StandardCharsets.US_ASCII);
        assertThat(ImageSniffer.detect(png)).isEqualTo("image/png");
        assertThat(ImageSniffer.detect(jpeg)).isEqualTo("image/jpeg");
        assertThat(ImageSniffer.detect(webp)).isEqualTo("image/webp");
        assertThat(ImageSniffer.detect("<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8))).isNull();
        assertThat(ImageSniffer.detect(new byte[3])).isNull();
    }
}
