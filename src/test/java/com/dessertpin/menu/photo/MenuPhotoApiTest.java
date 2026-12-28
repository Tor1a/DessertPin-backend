package com.dessertpin.menu.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dessertpin.support.AdminLogin;
import com.dessertpin.support.DbCleaner;
import com.dessertpin.support.IntegrationTest;
import com.dessertpin.support.RecordingPageRevalidator;
import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MenuPhotoApiTest extends IntegrationTest {

	static final int MAX = 2 * 1024 * 1024;

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RecordingPageRevalidator revalidator;

	AdminLogin admin;

	@BeforeEach
	void 준비() throws Exception {
		DbCleaner.clean(jdbc);
		admin = AdminLogin.login(mvc);
		revalidator.reset();
	}

	int menu(String status) throws Exception {
		String json = mvc.perform(admin.auth(post("/api/admin/menus")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"두쫀쿠\",\"slug\":\"dujjonku\"}"))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		int id = JsonPath.read(json, "$.id");
		jdbc.update("update menus set status = ? where id = ?", status, id);
		revalidator.reset();
		return id;
	}

	static byte[] png(int size, int fill) {
		byte[] bytes = new byte[size];
		Arrays.fill(bytes, (byte) fill);
		System.arraycopy(new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}, 0, bytes, 0, 8);
		return bytes;
	}

	/** credit, rightsConfirmed가 null이면 그 항목을 보내지 않는다. */
	ResultActions upload(int id, byte[] bytes, String credit, String rightsConfirmed) throws Exception {
		var request = multipart(HttpMethod.PUT, "/api/admin/menus/" + id + "/photo")
				.file(new MockMultipartFile("file", "a.png", "image/png", bytes));
		if (credit != null) {
			request.param("credit", credit);
		}
		if (rightsConfirmed != null) {
			request.param("rightsConfirmed", rightsConfirmed);
		}
		return mvc.perform(admin.auth(request));
	}

	String uploadedUrl(int id, byte[] bytes) throws Exception {
		String json = upload(id, bytes, "직접 촬영", "true").andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$.url");
	}

	void rejected(ResultActions result, String message) throws Exception {
		result.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PHOTO"))
				.andExpect(jsonPath("$.message").value(message));
		assertThat(jdbc.queryForObject("select count(*) from menu_photos", Integer.class)).isZero();
	}

	@Test
	void PNG를_올리면_공개_주소로_내려준다() throws Exception {
		int id = menu("TRENDING");
		byte[] bytes = png(100, 1);
		String json = upload(id, bytes, "  직접 촬영  ", "true").andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "private, no-store"))
				.andExpect(jsonPath("$.credit").value("직접 촬영"))
				.andReturn().getResponse().getContentAsString();
		String url = JsonPath.read(json, "$.url");
		assertThat(url).matches("/api/public/menus/dujjonku/photo\\?v=[0-9a-f]{12}");

		mvc.perform(get(url)).andExpect(status().isOk())
				.andExpect(content().bytes(bytes))
				.andExpect(header().string("Content-Type", "image/png"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("Content-Disposition", "inline"))
				.andExpect(header().string("Cache-Control", "public, max-age=31536000, immutable"));
		mvc.perform(admin.auth(get("/api/admin/menus/" + id))).andExpect(status().isOk())
				.andExpect(jsonPath("$.photo.url").value(url))
				.andExpect(jsonPath("$.photo.credit").value("직접 촬영"));
	}

	@Test
	void 사진이_없으면_상세의_photo는_null() throws Exception {
		int id = menu("TRENDING");
		mvc.perform(admin.auth(get("/api/admin/menus/" + id))).andExpect(status().isOk())
				.andExpect(jsonPath("$.photo").value((Object) null));
		mvc.perform(get("/api/public/menus/dujjonku/photo")).andExpect(status().isNotFound());
	}

	@Test
	void 파일_형식은_내용으로_판별한다() throws Exception {
		int id = menu("TRENDING");
		rejected(upload(id, "<html><script>".getBytes(), "직접 촬영", "true"),
				"사진은 JPG, PNG, WebP 파일만 올릴 수 있습니다");
	}

	@Test
	void 파일이_없으면_400() throws Exception {
		int id = menu("TRENDING");
		rejected(mvc.perform(admin.auth(multipart(HttpMethod.PUT, "/api/admin/menus/" + id + "/photo")
				.param("credit", "직접 촬영").param("rightsConfirmed", "true"))),
				"사진은 JPG, PNG, WebP 파일만 올릴 수 있습니다");
	}

	@Test
	void _2MB_초과는_400() throws Exception {
		int id = menu("TRENDING");
		rejected(upload(id, png(MAX + 1, 1), "직접 촬영", "true"), "사진은 2MB 이하여야 합니다");
		upload(id, png(MAX, 1), "직접 촬영", "true").andExpect(status().isOk());
	}

	@Test
	void 권한_확인_없으면_400() throws Exception {
		int id = menu("TRENDING");
		rejected(upload(id, png(100, 1), "직접 촬영", "false"), "사진 사용 권한을 확인해 주세요");
		rejected(upload(id, png(100, 1), "직접 촬영", null), "사진 사용 권한을 확인해 주세요");
		rejected(upload(id, png(100, 1), "직접 촬영", "yes"), "사진 사용 권한을 확인해 주세요");
	}

	@Test
	void 출처_표기_없으면_400() throws Exception {
		int id = menu("TRENDING");
		rejected(upload(id, png(100, 1), null, "true"), "사진 출처는 1~40자로 적어 주세요");
		rejected(upload(id, png(100, 1), "   ", "true"), "사진 출처는 1~40자로 적어 주세요");
		rejected(upload(id, png(100, 1), "가".repeat(41), "true"), "사진 출처는 1~40자로 적어 주세요");
		upload(id, png(100, 1), " " + "가".repeat(40) + " ", "true").andExpect(status().isOk());
	}

	@Test
	void 다시_올리면_교체되고_주소가_바뀐다() throws Exception {
		int id = menu("TRENDING");
		String first = uploadedUrl(id, png(100, 1));
		String second = uploadedUrl(id, png(100, 2));
		assertThat(second).isNotEqualTo(first);
		mvc.perform(get(second)).andExpect(status().isOk()).andExpect(content().bytes(png(100, 2)));
		assertThat(jdbc.queryForObject("select count(*) from menu_photos", Integer.class)).isOne();
	}

	@Test
	void 삭제하면_공개_주소는_404() throws Exception {
		int id = menu("TRENDING");
		String url = uploadedUrl(id, png(100, 1));
		mvc.perform(admin.auth(delete("/api/admin/menus/" + id + "/photo"))).andExpect(status().isNoContent());
		mvc.perform(get(url)).andExpect(status().isNotFound());
		mvc.perform(admin.auth(delete("/api/admin/menus/" + id + "/photo"))).andExpect(status().isNoContent());
	}

	@Test
	void 없는_메뉴는_404() throws Exception {
		upload(999_999, png(100, 1), "직접 촬영", "true").andExpect(status().isNotFound());
		mvc.perform(admin.auth(delete("/api/admin/menus/999999/photo"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/public/menus/nothing/photo")).andExpect(status().isNotFound());
	}

	@Test
	void 후보_메뉴_사진은_공개하지_않는다() throws Exception {
		int id = menu("CANDIDATE");
		String url = uploadedUrl(id, png(100, 1));
		mvc.perform(get(url)).andExpect(status().isNotFound());
		assertThat(revalidator.calls()).allSatisfy(paths -> assertThat(paths).containsExactly("/"));
	}

	@Test
	void 업로드와_삭제는_재검증한다() throws Exception {
		int id = menu("TRENDING");
		uploadedUrl(id, png(100, 1));
		assertThat(revalidator.calls()).hasSize(1);
		assertThat(revalidator.calls().get(0)).contains("/", "/menus/dujjonku");
		mvc.perform(admin.auth(delete("/api/admin/menus/" + id + "/photo"))).andExpect(status().isNoContent());
		assertThat(revalidator.calls()).hasSize(2);
		assertThat(revalidator.calls().get(1)).contains("/", "/menus/dujjonku");
		mvc.perform(admin.auth(delete("/api/admin/menus/" + id + "/photo"))).andExpect(status().isNoContent());
		assertThat(revalidator.calls()).hasSize(2);
	}

	@Test
	void 로그인_없이_업로드는_401() throws Exception {
		int id = menu("TRENDING");
		var csrf = mvc.perform(get("/api/admin/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		mvc.perform(multipart(HttpMethod.PUT, "/api/admin/menus/" + id + "/photo")
				.file(new MockMultipartFile("file", "a.png", "image/png", png(100, 1)))
				.param("credit", "직접 촬영").param("rightsConfirmed", "true")
				.cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue()))
				.andExpect(status().isUnauthorized());
		mvc.perform(delete("/api/admin/menus/" + id + "/photo").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue()))
				.andExpect(status().isUnauthorized());
	}
}
