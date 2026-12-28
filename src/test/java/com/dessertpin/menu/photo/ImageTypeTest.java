package com.dessertpin.menu.photo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ImageTypeTest {

	static byte[] bytes(int... values) {
		byte[] result = new byte[values.length];
		for (int i = 0; i < values.length; i++) {
			result[i] = (byte) values[i];
		}
		return result;
	}

	@Test
	void 세_형식을_앞_바이트로_판별한다() {
		assertThat(ImageType.detect(bytes(0xFF, 0xD8, 0xFF, 0xE0))).contains("image/jpeg");
		assertThat(ImageType.detect(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0))).contains("image/png");
		assertThat(ImageType.detect("RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.US_ASCII))).contains("image/webp");
	}

	@Test
	void 그_밖의_내용은_비어_있다() {
		assertThat(ImageType.detect("<html>".getBytes(StandardCharsets.US_ASCII))).isEmpty();
		assertThat(ImageType.detect(new byte[0])).isEmpty();
		assertThat(ImageType.detect("RIFF\0\0\0\0WAVEfmt ".getBytes(StandardCharsets.US_ASCII))).isEmpty();
		assertThat(ImageType.detect(bytes(0xFF, 0xD8))).isEmpty();
		assertThat(ImageType.detect(bytes(0x89, 0x50, 0x4E, 0x47))).isEmpty();
	}
}
