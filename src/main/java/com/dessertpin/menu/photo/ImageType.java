package com.dessertpin.menu.photo;

import java.util.Arrays;
import java.util.Optional;

/** 파일명이나 요청의 Content-Type은 믿지 않고 파일 앞 바이트로 이미지 형식을 판별한다. */
public final class ImageType {

	private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
	private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
	private static final byte[] RIFF = {'R', 'I', 'F', 'F'};
	private static final byte[] WEBP = {'W', 'E', 'B', 'P'};

	private ImageType() {
	}

	public static Optional<String> detect(byte[] head) {
		if (matches(head, 0, JPEG)) {
			return Optional.of("image/jpeg");
		}
		if (matches(head, 0, PNG)) {
			return Optional.of("image/png");
		}
		if (matches(head, 0, RIFF) && matches(head, 8, WEBP)) {
			return Optional.of("image/webp");
		}
		return Optional.empty();
	}

	private static boolean matches(byte[] head, int offset, byte[] signature) {
		return head.length >= offset + signature.length
				&& Arrays.equals(head, offset, offset + signature.length, signature, 0, signature.length);
	}
}
