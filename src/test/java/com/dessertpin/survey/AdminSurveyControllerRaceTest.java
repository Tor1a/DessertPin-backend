package com.dessertpin.survey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dessertpin.common.ApiError;
import com.dessertpin.survey.dto.SubmitChecksRequest;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

// 스프링 없이 컨트롤러만 만든다. 서비스 자리에는 정해진 예외를 던지는 손수 만든 대역을 쓴다.
class AdminSurveyControllerRaceTest {

	static class ThrowingSurveyService extends SurveyService {
		private final RuntimeException toThrow;

		ThrowingSurveyService(RuntimeException toThrow) {
			super(null, null, null, null, null, null, null, null, null, null);
			this.toThrow = toThrow;
		}

		@Override
		public SurveyOutcome submit(UUID storeId, UUID sessionId, List<CheckEntry> entries) {
			throw toThrow;
		}
	}

	static DataIntegrityViolationException violation(String constraint) {
		return new DataIntegrityViolationException("위반", new ConstraintViolationException("위반",
				new SQLException("x", "23505"), "insert", constraint));
	}

	AdminSurveyController controller(RuntimeException toThrow) {
		return new AdminSurveyController(null, new ThrowingSurveyService(toThrow), null);
	}

	SubmitChecksRequest request() {
		return new SubmitChecksRequest(UUID.randomUUID(), List.of(new SubmitChecksRequest.Entry(1,
				CheckResult.NOT_FOUND, null, null, null, null, null, null)));
	}

	@Test
	void 두_경합_제약_위반은_409_CHECK_SESSION_CONFLICT다() {
		for (String name : new String[] {AdminSurveyController.SESSION_MENU_UNIQUE,
				AdminSurveyController.DEFAULT_ROW_UNIQUE}) {
			ResponseEntity<?> res = controller(violation(name)).submit(UUID.randomUUID(), request());
			assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
			assertThat(((ApiError) res.getBody()).code()).isEqualTo("CHECK_SESSION_CONFLICT");
			assertThat(res.getHeaders().getCacheControl()).isEqualTo("private, no-store");
		}
	}

	@Test
	void 다른_무결성_위반은_매핑하지_않고_그대로_올린다() {
		for (DataIntegrityViolationException other : List.of(violation("menu_checks_menu_id_fkey"),
				violation(null), new DataIntegrityViolationException("원인 없음"))) {
			assertThatThrownBy(() -> controller(other).submit(UUID.randomUUID(), request())).isSameAs(other);
		}
	}
}
