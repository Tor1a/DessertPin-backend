package com.dessertpin.common;

import com.dessertpin.area.AreaInUseException;
import com.dessertpin.area.AreaNotFoundException;
import com.dessertpin.area.DuplicateAreaException;
import com.dessertpin.area.ReservedAreaSlugException;
import com.dessertpin.area.UnknownAreaException;
import com.dessertpin.discovery.DiscoveryAlreadyDecidedException;
import com.dessertpin.discovery.DiscoveryAlreadyRunningException;
import com.dessertpin.discovery.DiscoveryNotFoundException;
import com.dessertpin.menu.CandidateStatusReasonException;
import com.dessertpin.menu.DuplicateMenuException;
import com.dessertpin.menu.DuplicateTermException;
import com.dessertpin.menu.InvalidTermException;
import com.dessertpin.menu.TermIsMenuNameException;
import com.dessertpin.menu.TermNotFoundException;
import com.dessertpin.menu.chain.ChainNoteNotFoundException;
import com.dessertpin.menu.chain.DuplicateChainBrandException;
import com.dessertpin.menu.chain.InvalidChainNoteException;
import com.dessertpin.menu.InvalidStatusFilterException;
import com.dessertpin.menu.InvalidStatusTransitionException;
import com.dessertpin.menu.MenuNotDeletableException;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.photo.InvalidPhotoException;
import com.dessertpin.place.InvalidUpdatesRequestException;
import com.dessertpin.recheck.BlogRecheckAlreadyRunningException;
import com.dessertpin.recheck.BlogRecheckDisabledException;
import com.dessertpin.report.InvalidReportException;
import com.dessertpin.report.ReportDecisionException;
import com.dessertpin.search.decision.SearchDecisionException;
import com.dessertpin.signal.DuplicateSignalException;
import com.dessertpin.signal.InsufficientSignalsException;
import com.dessertpin.signal.InvalidSignalException;
import com.dessertpin.signal.SignalNotFoundException;
import com.dessertpin.store.StoreNotDeletableException;
import com.dessertpin.store.StoreNotFoundException;
import com.dessertpin.survey.CheckSessionConflictException;
import com.dessertpin.survey.EvidenceRequiredException;
import com.dessertpin.survey.EvidenceTooOldException;
import com.dessertpin.survey.InvalidSurveyException;
import com.dessertpin.survey.MenuNotTrackedException;
import com.dessertpin.survey.StoreMenuNotFoundException;
import com.dessertpin.survey.StoreNotSurveyableException;
import com.dessertpin.trend.TrendSourceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(AuthenticationException.class)
	ResponseEntity<ApiError> badCredentials(AuthenticationException e) {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
				.body(new ApiError("BAD_CREDENTIALS", "아이디 또는 비밀번호가 올바르지 않습니다."));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ApiError> unreadable(HttpMessageNotReadableException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", "요청 본문을 읽을 수 없습니다."));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ApiError> invalid(MethodArgumentNotValidException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", "요청 값이 올바르지 않습니다."));
	}

	@ExceptionHandler(InvalidReportException.class)
	ResponseEntity<ApiError> invalidReport(InvalidReportException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(ReportDecisionException.class)
	ResponseEntity<ApiError> reportDecision(ReportDecisionException e) {
		return ResponseEntity.status(e.getStatus()).body(new ApiError(e.getCode(), e.getMessage()));
	}

	@ExceptionHandler(InvalidStatusFilterException.class)
	ResponseEntity<ApiError> invalidStatusFilter(InvalidStatusFilterException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(CandidateStatusReasonException.class)
	ResponseEntity<ApiError> candidateStatusReason(CandidateStatusReasonException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(InvalidPhotoException.class)
	ResponseEntity<ApiError> invalidPhoto(InvalidPhotoException e) {
		return ResponseEntity.badRequest().body(new ApiError("INVALID_PHOTO", e.getMessage()));
	}

	/** 서블릿 컨테이너의 multipart 제한. 컨트롤러에 닿기 전에 난다. */
	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ResponseEntity<ApiError> uploadTooLarge(MaxUploadSizeExceededException e) {
		return invalidPhoto(new InvalidPhotoException(InvalidPhotoException.TOO_LARGE));
	}

	@ExceptionHandler(MenuNotFoundException.class)
	ResponseEntity<ApiError> notFound(MenuNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("MENU_NOT_FOUND", e.getMessage()));
	}

	@ExceptionHandler(DuplicateMenuException.class)
	ResponseEntity<ApiError> duplicate(DuplicateMenuException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("DUPLICATE_MENU", e.getMessage()));
	}

	@ExceptionHandler(InvalidStatusTransitionException.class)
	ResponseEntity<ApiError> invalidTransition(InvalidStatusTransitionException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError("INVALID_STATUS_TRANSITION", e.getMessage()));
	}

	@ExceptionHandler(DuplicateAreaException.class)
	ResponseEntity<ApiError> duplicateArea(DuplicateAreaException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("DUPLICATE_AREA", e.getMessage()));
	}

	@ExceptionHandler(StoreNotFoundException.class)
	ResponseEntity<ApiError> storeNotFound(StoreNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("STORE_NOT_FOUND", e.getMessage()));
	}

	@ExceptionHandler(UnknownAreaException.class)
	ResponseEntity<ApiError> unknownArea(UnknownAreaException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(ReservedAreaSlugException.class)
	ResponseEntity<ApiError> reservedAreaSlug(ReservedAreaSlugException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(InvalidUpdatesRequestException.class)
	ResponseEntity<ApiError> invalidUpdatesRequest(InvalidUpdatesRequestException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ResponseEntity<ApiError> typeMismatch(MethodArgumentTypeMismatchException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", "요청 값의 형식이 올바르지 않습니다."));
	}

	@ExceptionHandler(StoreMenuNotFoundException.class)
	ResponseEntity<ApiError> storeMenuNotFound(StoreMenuNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("STORE_MENU_NOT_FOUND", e.getMessage()));
	}

	@ExceptionHandler(StoreNotSurveyableException.class)
	ResponseEntity<ApiError> storeNotSurveyable(StoreNotSurveyableException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("STORE_NOT_SURVEYABLE", e.getMessage()));
	}

	@ExceptionHandler(MenuNotTrackedException.class)
	ResponseEntity<ApiError> menuNotTracked(MenuNotTrackedException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("MENU_NOT_TRACKED", e.getMessage()));
	}

	@ExceptionHandler(EvidenceRequiredException.class)
	ResponseEntity<ApiError> evidenceRequired(EvidenceRequiredException e) {
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError("EVIDENCE_REQUIRED", e.getMessage()));
	}

	@ExceptionHandler(EvidenceTooOldException.class)
	ResponseEntity<ApiError> evidenceTooOld(EvidenceTooOldException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("EVIDENCE_TOO_OLD", e.getMessage()));
	}

	@ExceptionHandler(CheckSessionConflictException.class)
	ResponseEntity<ApiError> checkSessionConflict(CheckSessionConflictException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("CHECK_SESSION_CONFLICT", e.getMessage()));
	}

	@ExceptionHandler(InvalidSurveyException.class)
	ResponseEntity<ApiError> invalidSurvey(InvalidSurveyException e) {
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(DuplicateTermException.class)
	ResponseEntity<ApiError> duplicateTerm(DuplicateTermException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("DUPLICATE_TERM", e.getMessage()));
	}

	@ExceptionHandler(TermIsMenuNameException.class)
	ResponseEntity<ApiError> termIsMenuName(TermIsMenuNameException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("TERM_IS_MENU_NAME", e.getMessage()));
	}

	@ExceptionHandler(TermNotFoundException.class)
	ResponseEntity<ApiError> termNotFound(TermNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("TERM_NOT_FOUND", e.getMessage()));
	}

	@ExceptionHandler(InvalidTermException.class)
	ResponseEntity<ApiError> invalidTerm(InvalidTermException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(DuplicateChainBrandException.class)
	ResponseEntity<ApiError> duplicateChainBrand(DuplicateChainBrandException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError("DUPLICATE_CHAIN_BRAND", e.getMessage()));
	}

	@ExceptionHandler(ChainNoteNotFoundException.class)
	ResponseEntity<ApiError> chainNoteNotFound(ChainNoteNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("CHAIN_NOTE_NOT_FOUND", e.getMessage()));
	}

	@ExceptionHandler(InvalidChainNoteException.class)
	ResponseEntity<ApiError> invalidChainNote(InvalidChainNoteException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(InsufficientSignalsException.class)
	ResponseEntity<ApiError> insufficientSignals(InsufficientSignalsException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("INSUFFICIENT_SIGNALS", e.getMessage()));
	}

	@ExceptionHandler(DuplicateSignalException.class)
	ResponseEntity<ApiError> duplicateSignal(DuplicateSignalException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("DUPLICATE_SIGNAL", e.getMessage()));
	}

	@ExceptionHandler(SignalNotFoundException.class)
	ResponseEntity<ApiError> signalNotFound(SignalNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("SIGNAL_NOT_FOUND", e.getMessage()));
	}

	@ExceptionHandler(InvalidSignalException.class)
	ResponseEntity<ApiError> invalidSignal(InvalidSignalException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
	}

	@ExceptionHandler(MenuNotDeletableException.class)
	ResponseEntity<ApiError> menuNotDeletable(MenuNotDeletableException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("MENU_NOT_DELETABLE", e.getMessage()));
	}

	@ExceptionHandler(StoreNotDeletableException.class)
	ResponseEntity<ApiError> storeNotDeletable(StoreNotDeletableException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("STORE_NOT_DELETABLE", e.getMessage()));
	}

	@ExceptionHandler(AreaNotFoundException.class)
	ResponseEntity<ApiError> areaNotFound(AreaNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("AREA_NOT_FOUND", e.getMessage()));
	}

	@ExceptionHandler(AreaInUseException.class)
	ResponseEntity<ApiError> areaInUse(AreaInUseException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("AREA_IN_USE", e.getMessage()));
	}

	@ExceptionHandler(DiscoveryNotFoundException.class)
	ResponseEntity<ApiError> discoveryNotFound(DiscoveryNotFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("DISCOVERY_NOT_FOUND", e.getMessage()));
	}

	@ExceptionHandler(DiscoveryAlreadyDecidedException.class)
	ResponseEntity<ApiError> discoveryAlreadyDecided(DiscoveryAlreadyDecidedException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError("DISCOVERY_ALREADY_DECIDED", e.getMessage()));
	}

	@ExceptionHandler(DiscoveryAlreadyRunningException.class)
	ResponseEntity<ApiError> discoveryAlreadyRunning(DiscoveryAlreadyRunningException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError("DISCOVERY_ALREADY_RUNNING", e.getMessage()));
	}

	@ExceptionHandler(BlogRecheckAlreadyRunningException.class)
	ResponseEntity<ApiError> blogRecheckRunning(BlogRecheckAlreadyRunningException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError("BLOG_RECHECK_RUNNING", e.getMessage()));
	}

	@ExceptionHandler(BlogRecheckDisabledException.class)
	ResponseEntity<ApiError> blogRecheckDisabled(BlogRecheckDisabledException e) {
		return ResponseEntity.badRequest().body(new ApiError("BLOG_RECHECK_DISABLED", e.getMessage()));
	}

	@ExceptionHandler(SearchDecisionException.class)
	ResponseEntity<ApiError> searchDecision(SearchDecisionException e) {
		return ResponseEntity.status(e.getStatus()).body(new ApiError(e.getCode(), e.getMessage()));
	}

	@ExceptionHandler(TrendSourceException.class)
	ResponseEntity<ApiError> trendSource(TrendSourceException e) {
		// 메시지에는 상태 코드나 예외 종류만 들어 있다(응답 본문·키 없음).
		log.warn("검색 추이 조회 실패: reason={}, message={}", e.reason(), e.getMessage());
		HttpStatus status;
		ApiError body;
		switch (e.reason()) {
			case UNAVAILABLE -> {
				status = HttpStatus.SERVICE_UNAVAILABLE;
				body = new ApiError("TREND_SOURCE_UNAVAILABLE", "검색 추이 API 키가 설정되지 않았습니다.");
			}
			case RATE_LIMITED, DAILY_QUOTA -> {
				status = HttpStatus.SERVICE_UNAVAILABLE;
				body = new ApiError("TREND_RATE_LIMITED", "검색 추이 호출 한도를 넘었습니다. 내일 다시 시도하세요.");
			}
			case AUTH_FAILED -> {
				status = HttpStatus.SERVICE_UNAVAILABLE;
				body = new ApiError("TREND_SOURCE_AUTH_FAILED", "검색 추이 API 키가 올바르지 않습니다. 키를 확인하세요.");
			}
			default -> {
				status = HttpStatus.BAD_GATEWAY;
				body = new ApiError("TREND_SOURCE_FAILED", "검색 추이를 가져오지 못했습니다. 잠시 뒤 다시 시도하세요.");
			}
		}
		return ResponseEntity.status(status).header(HttpHeaders.CACHE_CONTROL, "private, no-store").body(body);
	}
}
