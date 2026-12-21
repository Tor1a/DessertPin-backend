package com.dessertpin.menu;

import java.text.Normalizer;
import java.util.Locale;

public final class TermNormalizer {

	private TermNormalizer() {
	}

	/** NFKC 정규화 → 모든 공백 문자 제거 → 소문자. 결과가 비면 IllegalArgumentException. */
	public static String normalize(String raw) {
		if (raw == null) {
			throw new IllegalArgumentException("검색어가 비어 있습니다.");
		}
		String nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC);
		StringBuilder sb = new StringBuilder(nfkc.length());
		nfkc.codePoints().filter(cp -> !Character.isWhitespace(cp) && !Character.isSpaceChar(cp))
				.forEach(sb::appendCodePoint);
		String result = sb.toString().toLowerCase(Locale.ROOT);
		if (result.isEmpty()) {
			throw new IllegalArgumentException("검색어가 비어 있습니다.");
		}
		return result;
	}
}
