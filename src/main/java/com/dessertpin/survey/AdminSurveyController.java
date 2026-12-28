package com.dessertpin.survey;

import com.dessertpin.common.ApiError;
import com.dessertpin.survey.dto.SetHiddenRequest;
import com.dessertpin.survey.dto.StoreMenuResponse;
import com.dessertpin.survey.dto.SubmitChecksRequest;
import com.dessertpin.survey.dto.SubmitChecksResponse;
import com.dessertpin.survey.dto.SurveyResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminSurveyController {

	private static final String NO_STORE = "private, no-store";

	private final SurveyQueryService queries;
	private final SurveyService surveys;
	private final StoreMenuService storeMenus;

	@GetMapping("/survey")
	ResponseEntity<SurveyResponse> survey(@RequestParam(required = false) Integer areaId,
			@RequestParam(defaultValue = "false") boolean due) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(queries.survey(areaId, due));
	}

	@PostMapping("/stores/{storeId}/checks")
	ResponseEntity<?> submit(@PathVariable UUID storeId, @Valid @RequestBody SubmitChecksRequest request) {
		try {
			return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE).body(SubmitChecksResponse
					.from(surveys.submit(storeId, request.sessionId(), request.toEntries())));
		} catch (DataIntegrityViolationException e) {
			// 같은 조사가 동시에 두 번 들어와 둘 다 사전 확인을 통과한 경우만 다룬다. 그 밖의 위반은 그대로 올린다.
			String constraint = raceConstraint(e);
			if (constraint == null) {
				throw e;
			}
			log.warn("조사 저장이 동시에 겹쳐 제약 위반으로 거부되었습니다: {}", constraint);
			return ResponseEntity.status(HttpStatus.CONFLICT).header(HttpHeaders.CACHE_CONTROL, NO_STORE)
					.body(new ApiError("CHECK_SESSION_CONFLICT",
							"같은 조사가 동시에 저장되었습니다. 화면을 새로 불러온 뒤 다시 시도하세요."));
		}
	}

	@PatchMapping("/store-menus/{id}/hidden")
	ResponseEntity<StoreMenuResponse> setHidden(@PathVariable UUID id, @Valid @RequestBody SetHiddenRequest request) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, NO_STORE)
				.body(StoreMenuResponse.from(storeMenus.setHidden(id, request.hidden())));
	}

	static final String SESSION_MENU_UNIQUE = "menu_checks_check_session_id_menu_id_key";
	static final String DEFAULT_ROW_UNIQUE = "uq_store_menu_default";

	/** 경합으로 생길 수 있는 두 제약의 이름이면 그 이름을, 아니면 null. */
	static String raceConstraint(Throwable e) {
		for (Throwable t = e; t != null; t = t.getCause()) {
			if (t instanceof ConstraintViolationException cve) {
				String name = cve.getConstraintName();
				if (SESSION_MENU_UNIQUE.equals(name) || DEFAULT_ROW_UNIQUE.equals(name)) {
					return name;
				}
			}
			if (t.getCause() == t) {
				break;
			}
		}
		return null;
	}
}
