package com.dessertpin.recheck;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** 매장 주소와 상권 이름에서 블로그 글의 동네를 확인할 낱말을 뽑는다. */
public final class TownWords {

	private static final Pattern PARENTHESIZED = Pattern.compile("\\([^)]*\\)");
	private static final Pattern NUMBERED_LANE = Pattern.compile("\\d+번길$");
	private static final String DISTRICT_SUFFIXES = "시군구";
	private static final String NEIGHBORHOOD_SUFFIXES = "동읍면";
	private static final String ROAD_SUFFIXES = "로길";
	private static final int MIN_STEM_LENGTH = 2;

	private TownWords() {
	}

	public static Set<String> of(String address, List<String> areaNames) {
		Set<String> words = new LinkedHashSet<>();
		if (address != null) {
			for (String word : split(PARENTHESIZED.matcher(address).replaceAll(" "))) {
				addAddressWord(words, word);
			}
		}
		for (String areaName : areaNames) {
			for (String word : split(areaName)) {
				addAreaWord(words, word);
			}
		}
		return words;
	}

	private static String[] split(String text) {
		return text.strip().split("[\\s,]+");
	}

	private static void addAddressWord(Set<String> words, String word) {
		if (word.isEmpty() || Character.isDigit(word.charAt(0)) || word.contains("(") || word.contains(")")) {
			return;
		}
		if (NUMBERED_LANE.matcher(word).find()) {
			// "부일로205번길" -> "부일로"와 접미사를 뗀 "부일".
			addAreaWord(words, NUMBERED_LANE.matcher(word).replaceFirst(""));
		} else if (endsWithAny(word, DISTRICT_SUFFIXES) || endsWithAny(word, NEIGHBORHOOD_SUFFIXES)) {
			words.add(EvidenceMatcher.normalize(word));
			addIfLongEnough(words, stem(word));
		} else if (endsWithAny(word, ROAD_SUFFIXES)) {
			addIfLongEnough(words, stem(word));
		}
	}

	private static void addAreaWord(Set<String> words, String word) {
		addIfLongEnough(words, word);
		if (endsWithAny(word, DISTRICT_SUFFIXES + NEIGHBORHOOD_SUFFIXES + ROAD_SUFFIXES)) {
			addIfLongEnough(words, stem(word));
		}
	}

	private static boolean endsWithAny(String word, String suffixes) {
		return !word.isEmpty() && suffixes.indexOf(word.charAt(word.length() - 1)) >= 0;
	}

	private static String stem(String word) {
		return word.substring(0, word.length() - 1);
	}

	private static void addIfLongEnough(Set<String> words, String word) {
		String normalized = EvidenceMatcher.normalize(word);
		if (normalized.length() >= MIN_STEM_LENGTH) {
			words.add(normalized);
		}
	}
}
