package com.dessertpin.signal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class EvidenceKeysTest {

	static final Instant AT = Instant.parse("2026-12-20T15:30:00Z");

	@Test
	void 스킴_www_끝_빗금_우물정_뒤는_같은_게시물이다() {
		assertThat(EvidenceKeys.post("https://www.Example.com/a/b/")).isEqualTo("example.com/a/b");
		assertThat(EvidenceKeys.post("http://example.com/a/b")).isEqualTo("example.com/a/b");
		assertThat(EvidenceKeys.post(" https://example.com:443/a/b#frag ")).isEqualTo("example.com/a/b");
	}

	@Test
	void 경로의_대소문자는_지킨다() {
		assertThat(EvidenceKeys.post("https://example.com/A")).isNotEqualTo(EvidenceKeys.post("https://example.com/a"));
	}

	@Test
	void 추적용_쿼리를_버리고_남은_쿼리는_이름순으로_놓는다() {
		assertThat(EvidenceKeys.post("https://example.com/p?utm_source=x&b=2&a=1")).isEqualTo("example.com/p?a=1&b=2");
		assertThat(EvidenceKeys.post("https://example.com/p?igsh=1&igshid=2&fbclid=3&gclid=4&si=5"))
			.isEqualTo("example.com/p");
	}

	@Test
	void 네이버_블로그는_PostView_주소와_짧은_주소가_같다() {
		String shortUrl = EvidenceKeys.post("https://blog.naver.com/cafe_a/223");
		assertThat(EvidenceKeys.post("https://m.blog.naver.com/PostView.naver?blogId=cafe_a&logNo=223"))
			.isEqualTo(shortUrl);
		assertThat(EvidenceKeys.post("https://blog.naver.com/PostView.nhn?logNo=223&blogId=cafe_a"))
			.isEqualTo(shortUrl);
		assertThat(EvidenceKeys.post("https://blog.naver.com/PostView.naver?blogId=cafe_a&logNo=224"))
			.isNotEqualTo(shortUrl);
	}

	@Test
	void 소문자로_저장된_PostView_출처도_짧은_주소와_같다() {
		assertThat(EvidenceKeys.source("https://m.blog.naver.com/postview.naver?blogid=cafe_a&logno=223"))
			.isEqualTo("blog.naver.com/cafe_a/223");
		assertThat(EvidenceKeys.source("https://blog.naver.com/postview.nhn?blogid=cafe_a&logno=223"))
			.isEqualTo("blog.naver.com/cafe_a/223");
	}

	@Test
	void blogId나_logNo가_없는_PostView_주소는_일반_규칙을_따른다() {
		assertThat(EvidenceKeys.post("https://blog.naver.com/PostView.naver?blogId=cafe_a"))
			.isEqualTo("blog.naver.com/PostView.naver?blogId=cafe_a");
		assertThat(EvidenceKeys.post("https://blog.naver.com/PostView.naver?logNo=223&blogId="))
			.isEqualTo("blog.naver.com/PostView.naver?blogId=&logNo=223");
	}

	@Test
	void 인스타그램은_reel과_p가_같고_코드의_대소문자는_다르게_본다() {
		assertThat(EvidenceKeys.post("https://www.instagram.com/reel/AbC1/?igsh=zz"))
			.isEqualTo(EvidenceKeys.post("https://instagram.com/p/AbC1"))
			.isEqualTo("instagram.com/p/AbC1");
		assertThat(EvidenceKeys.post("https://instagram.com/p/AbC1"))
			.isNotEqualTo(EvidenceKeys.post("https://instagram.com/p/abc1"));
	}

	@Test
	void 읽을_수_없는_주소는_공백을_떼고_소문자로_쓴다() {
		assertThat(EvidenceKeys.post(" http://exa mple.com/ X ")).isEqualTo("http://exa mple.com/ x");
	}

	@Test
	void 링크가_없으면_게시물_식별값도_없다() {
		assertThat(EvidenceKeys.post(null)).isNull();
		assertThat(EvidenceKeys.post("  ")).isNull();
	}

	@Test
	void 출처는_공백과_앞의_골뱅이를_떼고_소문자로_본다() {
		assertThat(EvidenceKeys.source(" @Cafe_A ")).isEqualTo("cafe_a");
		assertThat(EvidenceKeys.source("https://www.instagram.com/p/AbC1/")).isEqualTo("instagram.com/p/abc1");
		assertThat(EvidenceKeys.source("https://m.blog.naver.com/PostView.naver?blogId=Cafe_A&logNo=223"))
			.isEqualTo("blog.naver.com/cafe_a/223");
		assertThat(EvidenceKeys.source("  ")).isNull();
		assertThat(EvidenceKeys.source("@")).isEqualTo("@");
		assertThat(EvidenceKeys.source(null)).isNull();
	}

	@Test
	void 공급과_관찰은_출처와_게시물_두_식별값을_가진다() {
		for (SignalType type : new SignalType[] { SignalType.SUPPLY, SignalType.OBSERVATION }) {
			assertThat(EvidenceKeys.identities(MenuSignal.of(1, type, "store:x", "https://example.com/a", null, AT)))
				.containsExactlyInAnyOrder("src:store:x", "post:example.com/a");
			assertThat(EvidenceKeys.identities(MenuSignal.of(1, type, "store:x", null, null, AT)))
				.containsExactly("src:store:x");
		}
	}

	@Test
	void 수요_신호는_한국_날짜의_집계_기간_하나만_가진다() {
		assertThat(EvidenceKeys.identities(MenuSignal.of(1, SignalType.EXTERNAL_DEMAND, "naver-datalab",
				"https://datalab.naver.com/", null, AT)))
			.containsExactly("period:EXTERNAL_DEMAND:naver-datalab:2026-12-21");
		assertThat(EvidenceKeys.identities(MenuSignal.of(1, SignalType.INTERNAL_DEMAND, null, null, null, AT)))
			.containsExactly("period:INTERNAL_DEMAND::2026-12-21");
	}
}
