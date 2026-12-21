package com.dessertpin.common;

import com.dessertpin.area.DuplicateAreaException;
import com.dessertpin.area.UnknownAreaException;
import com.dessertpin.menu.DuplicateMenuException;
import com.dessertpin.menu.InvalidStatusFilterException;
import com.dessertpin.menu.InvalidStatusTransitionException;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.store.StoreNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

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

	@ExceptionHandler(InvalidStatusFilterException.class)
	ResponseEntity<ApiError> invalidStatusFilter(InvalidStatusFilterException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", e.getMessage()));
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

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ResponseEntity<ApiError> typeMismatch(MethodArgumentTypeMismatchException e) {
		return ResponseEntity.badRequest().body(new ApiError("VALIDATION_FAILED", "요청 값의 형식이 올바르지 않습니다."));
	}
}
