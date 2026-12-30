package com.dessertpin.recheck;

import com.dessertpin.discovery.BlogPost;
import com.dessertpin.survey.ListingPolicy;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** 블로그 글이 "이 가게가 이 메뉴를 판다"는 근거가 되는지 판정한다. */
public final class EvidenceMatcher {

	private static final Pattern HTML_TAG = Pattern.compile("<[^>]*>");
	private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");
	private static final String BRANCH_SUFFIX = "점";
	private static final String MAIN_BRANCH = "본점";
	private static final int MENU_WINDOW = 40;
	private static final int MIN_BRANCH_STEM_LENGTH = 2;
	private static final int MIN_JUDGEABLE_NAME_LENGTH = 3;

	private EvidenceMatcher() {
	}

	/** 조건을 모두 만족하는 글 중 가장 최근 글. 날짜가 같으면 목록 앞쪽 글. */
	public static Optional<BlogPost> bestMatch(List<BlogPost> posts, MatchTarget target, LocalDate today) {
		StoreName name = StoreName.parse(target.storeName());
		List<String> menuTerms = normalizeAll(target.menuTerms());
		List<String> townWords = normalizeAll(target.townWords());
		LocalDate oldest = today.minusDays(ListingPolicy.EVIDENCE_MAX_AGE_DAYS);

		BlogPost best = null;
		for (BlogPost post : posts) {
			if (post.postDate().isBefore(oldest) || (best != null && !post.postDate().isAfter(best.postDate()))) {
				continue;
			}
			String title = normalize(post.title());
			String text = title + normalize(post.description());
			if (name.appearsIn(text)
				&& mentionsMenu(title, text, name.base(), menuTerms)
				&& townWords.stream().anyMatch(text::contains)) {
				best = post;
			}
		}
		return Optional.ofNullable(best);
	}

	/** HTML 태그와 공백을 없애고 문자 참조를 되돌린 소문자 문자열. */
	public static String normalize(String s) {
		String text = HTML_TAG.matcher(s).replaceAll("")
			.replace("&lt;", "<")
			.replace("&gt;", ">")
			.replace("&quot;", "\"")
			.replace("&#39;", "'")
			// 마지막에 풀어야 "&amp;lt;"가 두 번 풀리지 않는다.
			.replace("&amp;", "&");
		return WHITESPACE.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
	}

	/** 이름이 짧으면 다른 글이 맞기 쉬워 자동 판정하지 않는다. */
	public static boolean judgeable(String storeName) {
		return StoreName.parse(storeName).base().length() >= MIN_JUDGEABLE_NAME_LENGTH;
	}

	private static List<String> normalizeAll(Iterable<String> words) {
		List<String> normalized = new ArrayList<>();
		for (String word : words) {
			String value = normalize(word);
			if (!value.isEmpty()) {
				normalized.add(value);
			}
		}
		return normalized;
	}

	// 메뉴가 제목에 있거나, 가게 이름이 나온 어느 자리든 앞뒤 40자 안에 있어야 한다.
	private static boolean mentionsMenu(String title, String text, String storeName, List<String> menuTerms) {
		if (menuTerms.stream().anyMatch(title::contains)) {
			return true;
		}
		for (int at = text.indexOf(storeName); at >= 0; at = text.indexOf(storeName, at + 1)) {
			String nearName = text.substring(Math.max(0, at - MENU_WINDOW),
				Math.min(text.length(), at + storeName.length() + MENU_WINDOW));
			if (menuTerms.stream().anyMatch(nearName::contains)) {
				return true;
			}
		}
		return false;
	}

	/** 정규화한 가게 이름. "본점 이름 + …점" 꼴이면 branch에 지점어가 들어간다. 지점어가 "본점"이면 요구하지 않는다. */
	private record StoreName(String base, String branch) {

		static StoreName parse(String storeName) {
			String[] words = storeName.strip().split("[\\s\\p{Z}]+");
			if (words.length > 1 && words[words.length - 1].endsWith(BRANCH_SUFFIX)) {
				String base = String.join("", Arrays.copyOf(words, words.length - 1));
				String last = words[words.length - 1];
				return new StoreName(normalize(base), MAIN_BRANCH.equals(last) ? null : normalize(last));
			}
			return new StoreName(normalize(storeName), null);
		}

		boolean appearsIn(String text) {
			if (base.isEmpty() || !text.contains(base)) {
				return false;
			}
			if (branch == null || text.contains(branch)) {
				return true;
			}
			String stem = branch.substring(0, branch.length() - 1);
			return stem.length() >= MIN_BRANCH_STEM_LENGTH && text.contains(stem);
		}
	}
}
