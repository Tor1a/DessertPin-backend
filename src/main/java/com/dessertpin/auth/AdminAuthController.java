package com.dessertpin.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminAuthController {

	record MeResponse(String username) {
	}

	record LoginRequest(String username, String password) {
	}

	private final AuthenticationManager authenticationManager;
	private final SecurityContextRepository securityContextRepository;
	private final CsrfTokenRepository csrfTokenRepository;
	private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();
	private final ChangeSessionIdAuthenticationStrategy sessionStrategy = new ChangeSessionIdAuthenticationStrategy();

	public AdminAuthController(AuthenticationManager authenticationManager,
			SecurityContextRepository securityContextRepository,
			CsrfTokenRepository csrfTokenRepository) {
		this.csrfTokenRepository = csrfTokenRepository;
		this.authenticationManager = authenticationManager;
		this.securityContextRepository = securityContextRepository;
	}

	@GetMapping("/csrf")
	ResponseEntity<Void> csrf(CsrfToken token) {
		token.getToken(); // 지연 토큰을 실제로 읽어야 XSRF-TOKEN 쿠키가 발급된다.
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/login")
	ResponseEntity<Void> login(@RequestBody LoginRequest body, HttpServletRequest request,
			HttpServletResponse response) {
		String username = body.username() == null ? "" : body.username();
		String password = body.password() == null ? "" : body.password();
		Authentication auth = authenticationManager
				.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, password));
		if (request.getSession(false) != null) {
			sessionStrategy.onAuthentication(auth, request, response); // 세션 고정 공격 방지
		}
		SecurityContext context = holder.createEmptyContext();
		context.setAuthentication(auth);
		holder.setContext(context);
		securityContextRepository.saveContext(context, request, response);
		csrfTokenRepository.saveToken(null, request, response); // 로그인 뒤 CSRF 토큰 교체: 쿠키를 지워 새로 받게 한다
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/logout")
	ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
		holder.clearContext();
		csrfTokenRepository.saveToken(null, request, response);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/me")
	MeResponse me(Authentication authentication) {
		return new MeResponse(authentication.getName());
	}
}
