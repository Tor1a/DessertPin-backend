package com.dessertpin.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class AdminAuthTest extends IntegrationTest {

	static final String GOOD = "{\"username\":\"admin\",\"password\":\"test-password\"}";
	static final String BAD = "{\"username\":\"admin\",\"password\":\"wrong\"}";

	@Autowired
	MockMvc mvc;

	Cookie csrfCookie() throws Exception {
		MvcResult r = mvc.perform(get("/api/admin/csrf"))
				.andExpect(status().isNoContent())
				.andExpect(cookie().exists("XSRF-TOKEN"))
				.andExpect(cookie().httpOnly("XSRF-TOKEN", false))
				.andReturn();
		return r.getResponse().getCookie("XSRF-TOKEN");
	}

	MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder b, Cookie csrf) {
		return b.cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue());
	}

	MockHttpServletRequestBuilder login(String body, Cookie csrf, MockHttpSession session) {
		return withCsrf(post("/api/admin/login"), csrf)
				.session(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body);
	}

	@Test
	void CSRF_토큰_없이_로그인하면_403() throws Exception {
		mvc.perform(post("/api/admin/login").contentType(MediaType.APPLICATION_JSON).content(GOOD))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("CSRF_REJECTED"));
	}

	@Test
	void 틀린_CSRF_토큰이면_403() throws Exception {
		Cookie csrf = csrfCookie();
		mvc.perform(post("/api/admin/login").cookie(csrf).header("X-XSRF-TOKEN", "wrong")
						.contentType(MediaType.APPLICATION_JSON).content(GOOD))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("CSRF_REJECTED"));
	}

	@Test
	void 틀린_비밀번호는_401_BAD_CREDENTIALS() throws Exception {
		mvc.perform(login(BAD, csrfCookie(), new MockHttpSession()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
	}

	@Test
	void 로그인하면_204이고_me가_사용자명을_돌려준다() throws Exception {
		Cookie csrf = csrfCookie();
		MockHttpSession session = new MockHttpSession();
		mvc.perform(login(GOOD, csrf, session)).andExpect(status().isNoContent());
		mvc.perform(get("/api/admin/me").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.username").value("admin"));
	}

	@Test
	void 로그인하면_세션_ID가_바뀐다() throws Exception {
		Cookie csrf = csrfCookie();
		MockHttpSession session = new MockHttpSession();
		session.setAttribute("touch", "1");
		String before = session.getId();
		// 브라우저가 기존 JSESSIONID 쿠키를 보내는 상황을 흉내 낸다.
		mvc.perform(login(GOOD, csrf, session).with(r -> {
			r.setRequestedSessionId(before);
			return r;
		})).andExpect(status().isNoContent());
		assertThat(session.getId()).isNotEqualTo(before);
	}

	@Test
	void 세션_없이_me를_부르면_401_JSON() throws Exception {
		mvc.perform(get("/api/admin/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void 로그아웃_뒤에는_me가_401() throws Exception {
		Cookie csrf = csrfCookie();
		MockHttpSession session = new MockHttpSession();
		mvc.perform(login(GOOD, csrf, session)).andExpect(status().isNoContent());
		mvc.perform(withCsrf(post("/api/admin/logout"), csrf).session(session))
				.andExpect(status().isNoContent());
		mvc.perform(get("/api/admin/me").session(session))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void 그_밖의_경로는_401() throws Exception {
		mvc.perform(get("/api/other")).andExpect(status().isUnauthorized());
	}

	@Test
	void 공개_경로와_health는_인증_없이_200_또는_404() throws Exception {
		int pub = mvc.perform(get("/api/public/menus")).andReturn().getResponse().getStatus();
		assertThat(pub).isIn(200, 404);
		mvc.perform(get("/actuator/health")).andExpect(status().isOk());
	}

	@Test
	void 로그인과_로그아웃은_CSRF_쿠키를_지우고_새_토큰을_받게_한다() throws Exception {
		// 브라우저처럼 XSRF-TOKEN 쿠키를 응답에서 받아 다음 요청에 실어 보낸다.
		MvcResult first = mvc.perform(get("/api/admin/csrf")).andExpect(status().isNoContent()).andReturn();
		Cookie a = first.getResponse().getCookie("XSRF-TOKEN");

		// (a) 쿠키를 보내면 새 토큰이 발급되지 않는다.
		MvcResult again = mvc.perform(get("/api/admin/csrf").cookie(a)).andExpect(status().isNoContent()).andReturn();
		Cookie reissued = again.getResponse().getCookie("XSRF-TOKEN");
		assertThat(reissued == null || reissued.getValue().equals(a.getValue())).isTrue();

		// (b) 로그인 응답이 쿠키를 만료시킨다. (c) 브라우저는 쿠키를 잃으므로 다음 요청은 새 값을 받는다.
		MockHttpSession session = new MockHttpSession();
		mvc.perform(login(GOOD, a, session))
				.andExpect(status().isNoContent())
				.andExpect(cookie().maxAge("XSRF-TOKEN", 0));
		Cookie b = mvc.perform(get("/api/admin/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		assertThat(b).isNotNull();
		assertThat(b.getValue()).isNotEqualTo(a.getValue());

		// 로그아웃도 같다.
		mvc.perform(withCsrf(post("/api/admin/logout"), b).session(session))
				.andExpect(status().isNoContent())
				.andExpect(cookie().maxAge("XSRF-TOKEN", 0));
		Cookie c = mvc.perform(get("/api/admin/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		assertThat(c).isNotNull();
		assertThat(c.getValue()).isNotEqualTo(b.getValue());
	}

	@Test
	void 잘못된_JSON_본문은_400_VALIDATION_FAILED() throws Exception {
		mvc.perform(login("{not json", csrfCookie(), new MockHttpSession()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}
}
