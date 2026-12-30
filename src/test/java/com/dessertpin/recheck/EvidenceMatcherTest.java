package com.dessertpin.recheck;

import static org.assertj.core.api.Assertions.assertThat;

import com.dessertpin.discovery.BlogPost;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EvidenceMatcherTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);
	private static final MatchTarget LEBBANG = new MatchTarget("르빵", List.of("머랭롤"), Set.of("부천"));

	private static BlogPost post(String title, String description) {
		return post(title, description, TODAY);
	}

	private static BlogPost post(String title, String description, LocalDate date) {
		return new BlogPost("https://blog.example/" + date + "/" + title.hashCode(), title, date, description);
	}

	private static boolean matches(MatchTarget target, BlogPost post) {
		return EvidenceMatcher.bestMatch(List.of(post), target, TODAY).isPresent();
	}

	@Test
	void 세_조건이_모두_맞으면_일치() {
		assertThat(matches(LEBBANG, post("<b>부천</b> 르빵 머랭롤 후기", ""))).isTrue();
	}

	@Test
	void 동네가_없으면_불일치() {
		assertThat(matches(LEBBANG, post("르빵 머랭롤 후기", "맛있었다"))).isFalse();
	}

	@Test
	void 가게_이름이_없으면_불일치() {
		assertThat(matches(LEBBANG, post("부천 머랭롤 후기", "맛있었다"))).isFalse();
	}

	@Test
	void 메뉴가_멀리_있으면_불일치() {
		assertThat(matches(LEBBANG, post("부천 나들이", "르빵" + "가".repeat(60) + "머랭롤"))).isFalse();
	}

	@Test
	void 메뉴는_이름_앞뒤_40자_안까지_인정한다() {
		assertThat(matches(LEBBANG, post("부천", "르빵" + "가".repeat(37) + "머랭롤"))).isTrue();
		assertThat(matches(LEBBANG, post("부천", "르빵" + "가".repeat(38) + "머랭롤"))).isFalse();
		assertThat(matches(LEBBANG, post("부천", "머랭롤" + "가".repeat(37) + "르빵"))).isTrue();
		assertThat(matches(LEBBANG, post("부천", "머랭롤" + "가".repeat(38) + "르빵"))).isFalse();
	}

	@Test
	void 지난_31일_글은_불일치() {
		assertThat(matches(LEBBANG, post("부천 르빵 머랭롤", "", TODAY.minusDays(31)))).isFalse();
	}

	@Test
	void 지난_30일_글은_일치() {
		assertThat(matches(LEBBANG, post("부천 르빵 머랭롤", "", TODAY.minusDays(30)))).isTrue();
	}

	@Test
	void 지점은_본점과_지점어가_둘_다_있어야_한다() {
		MatchTarget branch = new MatchTarget("르빵 중동점", List.of("머랭롤"), Set.of("부천"));
		assertThat(matches(branch, post("부천 르빵 머랭롤", ""))).isFalse();
		assertThat(matches(branch, post("부천 중동 빵집 머랭롤", ""))).isFalse();
		assertThat(matches(branch, post("부천 르빵 중동 머랭롤", ""))).isTrue();
		assertThat(matches(branch, post("부천 르빵 머랭롤", "중동점에 다녀왔다"))).isTrue();
	}

	@Test
	void 본점은_지점어로_요구하지_않는다() {
		MatchTarget main = new MatchTarget("르빵집 본점", List.of("머랭롤"), Set.of("부천"));
		assertThat(matches(main, post("부천 르빵집 머랭롤", ""))).isTrue();
		assertThat(EvidenceMatcher.judgeable("르빵집 본점")).isTrue();
		assertThat(EvidenceMatcher.judgeable("빵집 본점")).isFalse();
	}

	@Test
	void 가게_이름이_나오는_모든_자리의_앞뒤를_본다() {
		assertThat(matches(LEBBANG, post("부천", "르빵" + "가".repeat(100) + "르빵 머랭롤"))).isTrue();
		assertThat(matches(LEBBANG, post("부천", "르빵" + "가".repeat(100) + "르빵" + "나".repeat(60) + "머랭롤")))
			.isFalse();
	}

	@Test
	void 별칭으로도_맞는다() {
		MatchTarget target = new MatchTarget("르빵", List.of("", "두바이 쫀득 쿠키", "두쫀쿠"), Set.of("", "부천"));
		assertThat(matches(target, post("부천 르빵 두쫀쿠", ""))).isTrue();
		assertThat(matches(target, post("부천 르빵 쿠키", ""))).isFalse();
	}

	@Test
	void 가장_최근_글을_고른다() {
		BlogPost older = post("부천 르빵 머랭롤 1", "", TODAY.minusDays(5));
		BlogPost newest = post("부천 르빵 머랭롤 2", "", TODAY.minusDays(1));
		BlogPost sameDay = post("부천 르빵 머랭롤 3", "", TODAY.minusDays(1));
		BlogPost unrelated = post("다른 글", "", TODAY);

		assertThat(EvidenceMatcher.bestMatch(List.of(older, newest, sameDay, unrelated), LEBBANG, TODAY))
			.contains(newest);
	}

	@Test
	void 정규화는_태그와_공백을_지우고_문자_참조를_되돌린다() {
		assertThat(EvidenceMatcher.normalize("<b>Le</b> Pain &amp; &lt;A&gt; &quot;B&quot; &#39;C&#39;\u00a0&amp;lt;"))
			.isEqualTo("lepain&<a>\"b\"'c'&lt;");
	}

	@Test
	void 짧은_가게_이름은_판정하지_않는다() {
		assertThat(EvidenceMatcher.judgeable("빵집")).isFalse();
		assertThat(EvidenceMatcher.judgeable("르빵 집 중동점")).isTrue();
		assertThat(EvidenceMatcher.judgeable("르빵 중동점")).isFalse();
		assertThat(EvidenceMatcher.judgeable("르빵집")).isTrue();
	}
}
