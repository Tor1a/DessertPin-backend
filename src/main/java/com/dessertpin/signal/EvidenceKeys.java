package com.dessertpin.signal;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** 신호의 근거 식별값. 같은 메뉴에서 식별값이 겹치면 같은 근거다. 저장 값은 바꾸지 않고 판정할 때 계산한다. */
public final class EvidenceKeys {

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
	private static final Set<String> TRACKING_PARAMS = Set.of("igsh", "igshid", "fbclid", "gclid", "si");

	private EvidenceKeys() {
	}

	/** 게시물 식별값 {호스트}{경로}[?{쿼리}]. 주소로 읽을 수 없으면 소문자로 바꾼 원문, 비어 있으면 null. */
	public static String post(String evidenceUrl) {
		if (evidenceUrl == null || evidenceUrl.isBlank()) {
			return null;
		}
		String raw = evidenceUrl.strip();
		URI uri;
		try {
			uri = new URI(raw);
		} catch (URISyntaxException e) {
			return raw.toLowerCase(Locale.ROOT);
		}
		// getHost()는 밑줄이 든 호스트 등에서 null이라 authority를 직접 자른다.
		String authority = uri.getRawAuthority();
		if (authority == null) {
			return raw.toLowerCase(Locale.ROOT);
		}
		String host = authority.substring(authority.lastIndexOf('@') + 1)
			.replaceFirst(":\\d*$", "")
			.toLowerCase(Locale.ROOT)
			.replaceFirst("^(www\\.|m\\.)", "");
		String path = uri.getRawPath().replaceFirst("/+$", "");
		String query = uri.getRawQuery();
		if (host.equals("blog.naver.com") && (path.equalsIgnoreCase("/PostView.naver") || path.equalsIgnoreCase("/PostView.nhn"))) {
			String blogId = param(query, "blogId");
			String logNo = param(query, "logNo");
			if (blogId != null && logNo != null) {
				return host + "/" + blogId + "/" + logNo;
			}
		}
		if (host.equals("instagram.com")) {
			path = path.replaceFirst("^/reel/", "/p/");
		}
		String kept = query == null ? "" : Arrays.stream(query.split("&"))
			.filter(p -> !p.isEmpty() && !isTracking(name(p)))
			.sorted(Comparator.comparing(EvidenceKeys::name))
			.collect(Collectors.joining("&"));
		return host + path + (kept.isEmpty() ? "" : "?" + kept);
	}

	/** 출처 식별값. 앞의 @를 떼고 소문자로 본다. 주소면 게시물 규칙을 먼저 적용한다. 비어 있으면 null. */
	public static String source(String sourceKey) {
		if (sourceKey == null) {
			return null;
		}
		String key = sourceKey.strip();
		// "@"뿐인 출처는 그대로 둔다. 비우면 식별값이 없어 서로 다른 출처로 세어진다.
		if (key.length() > 1 && key.startsWith("@")) {
			key = key.substring(1);
		}
		if (key.isBlank()) {
			return null;
		}
		// 출처는 소문자로 저장되므로(MenuSignalService) 게시물 규칙의 PostView 경로·쿼리 이름은 대소문자를 가리지 않는다.
		if (key.regionMatches(true, 0, "http://", 0, 7) || key.regionMatches(true, 0, "https://", 0, 8)) {
			key = post(key);
		}
		return key.toLowerCase(Locale.ROOT);
	}

	public static Set<String> identities(MenuSignal s) {
		SignalType type = s.getSignalType();
		Set<String> keys = new LinkedHashSet<>();
		if (!type.needsSourceKey()) {
			// 수요 신호의 근거 링크는 게시물이 아니다(자동 신호는 모두 같은 데이터랩 주소를 쓴다).
			String sourceKey = s.getSourceKey() == null ? "" : s.getSourceKey();
			keys.add("period:" + type + ":" + sourceKey + ":" + LocalDate.ofInstant(s.getObservedAt(), KOREA));
			return keys;
		}
		String source = source(s.getSourceKey());
		if (source != null) {
			keys.add("src:" + source);
		}
		String post = post(s.getEvidenceUrl());
		if (post != null) {
			keys.add("post:" + post);
		}
		return keys;
	}

	private static boolean isTracking(String name) {
		return name.startsWith("utm_") || TRACKING_PARAMS.contains(name);
	}

	private static String name(String param) {
		int eq = param.indexOf('=');
		return eq < 0 ? param : param.substring(0, eq);
	}

	/** 값이 있는 첫 번째 쿼리 값. 이름의 대소문자는 가리지 않고 값은 그대로 둔다. 없으면 null. */
	private static String param(String query, String name) {
		if (query == null) {
			return null;
		}
		return Arrays.stream(query.split("&"))
			.filter(p -> p.regionMatches(true, 0, name + "=", 0, name.length() + 1) && p.length() > name.length() + 1)
			.map(p -> p.substring(name.length() + 1))
			.findFirst()
			.orElse(null);
	}
}
