package com.dessertpin.discovery;

import com.dessertpin.menu.TermNormalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 블로그 글 제목에서 디저트 이름 후보가 될 한글 단어를 뽑는다. */
public final class TitleTokenizer {

	private static final Pattern TAG = Pattern.compile("<[^>]*>");
	private static final Pattern ENTITY = Pattern.compile("&[a-zA-Z#0-9]+;");
	private static final Pattern HANGUL = Pattern.compile("[가-힣]{2,10}");
	private static final Map<String, String> ENTITY_CHARS = Map.of(
		"&amp;", "&", "&lt;", "<", "&gt;", ">", "&quot;", "\"", "&#39;", "'", "&apos;", "'");

	/** 긴 것부터 시도한다. */
	private static final List<String> PARTICLES = List.of(
		"으로", "에서", "까지", "부터", "이랑", "하고", "에게",
		"은", "는", "이", "가", "을", "를", "의", "도", "로", "와", "과", "랑", "에");

	private static final Set<String> STOP_WORDS = Set.of(
		"디저트", "카페", "후기", "맛집", "추천", "신상", "리뷰", "방문", "내돈내산", "솔직", "메뉴", "가격", "위치",
		"주차", "포장", "픽업", "예약", "주문", "선물", "답례품", "크리스마스", "연말", "홈파티", "케이크", "케익",
		"커피", "베이커리", "빵집", "빵", "쿠키", "간식", "편의점", "오늘", "요즘", "유행", "인기", "핫플", "데이트",
		"일상", "기록", "일기", "여행", "근처", "추천해요", "다녀왔어요", "먹어본", "다녀온", "신메뉴", "시즌", "한정",
		"출시", "이벤트", "할인", "배달", "택배", "주말", "평일", "분위기", "감성", "대형", "신상카페", "브런치",
		"맛있는", "달콤한", "겨울", "딸기", "초코", "말차", "과일", "음료", "라떼", "클래스", "원데이", "수제",
		"만들기", "레시피", "홈베이킹", "베이킹", "서울", "부산", "대구", "인천", "광주", "대전", "울산", "수원", "제주");

	private TitleTokenizer() {
	}

	/** 태그와 엔티티를 지우고 앞뒤 공백을 뗀 제목. */
	public static String cleanTitle(String rawTitle) {
		if (rawTitle == null) {
			return "";
		}
		String noTags = TAG.matcher(rawTitle).replaceAll("");
		return ENTITY.matcher(noTags).replaceAll(m -> Matcher.quoteReplacement(ENTITY_CHARS.getOrDefault(m.group(), " ")))
			.strip();
	}

	/** 제목에서 후보 단어를 순서대로 뽑는다. 값은 TermNormalizer.normalize 결과다. */
	public static Set<String> tokens(String rawTitle) {
		Set<String> result = new LinkedHashSet<>();
		if (rawTitle == null) {
			return result;
		}
		String text = ENTITY.matcher(TAG.matcher(rawTitle).replaceAll(" ")).replaceAll(" ");
		Matcher m = HANGUL.matcher(text);
		while (m.find()) {
			String token = m.group();
			if (STOP_WORDS.contains(token)) {
				continue;
			}
			if (token.length() >= 4) {
				token = stripParticle(token);
			}
			if (token.length() < 2 || STOP_WORDS.contains(token)) {
				continue;
			}
			result.add(TermNormalizer.normalize(token));
		}
		return result;
	}

	private static String stripParticle(String token) {
		for (String p : PARTICLES) {
			if (token.endsWith(p)) {
				return token.substring(0, token.length() - p.length());
			}
		}
		return token;
	}
}
