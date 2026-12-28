package com.dessertpin.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/** 실제 로그인 흐름(CSRF 발급 → 로그인 → 새 CSRF 발급)을 거친 관리자 세션. */
public final class AdminLogin {

	private final MockHttpSession session;
	private final Cookie csrf;

	private AdminLogin(MockHttpSession session, Cookie csrf) {
		this.session = session;
		this.csrf = csrf;
	}

	public static AdminLogin login(MockMvc mvc) throws Exception {
		Cookie first = csrf(mvc);
		MockHttpSession session = new MockHttpSession();
		mvc.perform(post("/api/admin/login").session(session).cookie(first).header("X-XSRF-TOKEN", first.getValue())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"admin\",\"password\":\"test-password\"}"))
				.andExpect(status().isNoContent());
		return new AdminLogin(session, csrf(mvc)); // 로그인이 CSRF 쿠키를 만료시키므로 새로 받는다.
	}

	private static Cookie csrf(MockMvc mvc) throws Exception {
		return mvc.perform(get("/api/admin/csrf")).andExpect(status().isNoContent()).andReturn().getResponse()
				.getCookie("XSRF-TOKEN");
	}

	/** 세션과 CSRF 쿠키/헤더를 실은 요청. */
	public MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b) {
		return b.session(session).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue());
	}

	public MockMultipartHttpServletRequestBuilder auth(MockMultipartHttpServletRequestBuilder b) {
		b.session(session).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue());
		return b;
	}

	public MockHttpSession session() {
		return session;
	}
}
