package com.dessertpin.config;

import com.dessertpin.common.ApiError;
import java.util.function.Supplier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(AdminProperties.class)
public class SecurityConfig {

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	UserDetailsService userDetailsService(AdminProperties props) {
		return new InMemoryUserDetailsManager(
				User.withUsername(props.username()).password(props.passwordHash()).roles("ADMIN").build());
	}

	@Bean
	AuthenticationManager authenticationManager(UserDetailsService users, PasswordEncoder encoder) {
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
		provider.setPasswordEncoder(encoder);
		return new ProviderManager(provider);
	}

	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository repo, JsonMapper json)
			throws Exception {
		AuthenticationEntryPoint unauthorized = (req, res, ex) -> write(res, json, HttpStatus.UNAUTHORIZED,
				new ApiError("UNAUTHENTICATED", "로그인이 필요합니다."));
		AccessDeniedHandler denied = (req, res, ex) -> {
			boolean csrf = ex instanceof MissingCsrfTokenException || ex instanceof InvalidCsrfTokenException;
			write(res, json, HttpStatus.FORBIDDEN, csrf
					? new ApiError("CSRF_REJECTED", "CSRF 토큰이 없거나 올바르지 않습니다.")
					: new ApiError("FORBIDDEN", "접근 권한이 없습니다."));
		};

		http
				.formLogin(f -> f.disable())
				.httpBasic(b -> b.disable())
				.logout(l -> l.disable())
				.securityContext(sc -> sc.securityContextRepository(repo))
				.csrf(csrf -> csrf
						.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
						.csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
				.exceptionHandling(e -> e.authenticationEntryPoint(unauthorized).accessDeniedHandler(denied))
				.authorizeHttpRequests(a -> a
						.requestMatchers(HttpMethod.GET, "/api/admin/csrf").permitAll()
						.requestMatchers(HttpMethod.POST, "/api/admin/login", "/api/admin/logout").permitAll()
						.requestMatchers("/api/admin/**").authenticated()
						.requestMatchers(HttpMethod.GET, "/api/public/**", "/actuator/health").permitAll()
						.anyRequest().authenticated());
		return http.build();
	}

	private static void write(jakarta.servlet.http.HttpServletResponse res, JsonMapper json, HttpStatus status,
			ApiError body) throws java.io.IOException {
		res.setStatus(status.value());
		res.setContentType(MediaType.APPLICATION_JSON_VALUE);
		res.setCharacterEncoding("UTF-8");
		res.getWriter().write(json.writeValueAsString(body));
	}

	/** 쿠키의 원본 토큰 값을 X-XSRF-TOKEN 헤더로 그대로 받는 SPA용 핸들러(XOR 마스킹 없음). */
	static final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

		private final CsrfTokenRequestAttributeHandler delegate = new CsrfTokenRequestAttributeHandler();

		@Override
		public void handle(jakarta.servlet.http.HttpServletRequest request,
				jakarta.servlet.http.HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
			delegate.handle(request, response, csrfToken);
		}

		@Override
		public String resolveCsrfTokenValue(jakarta.servlet.http.HttpServletRequest request, CsrfToken csrfToken) {
			return delegate.resolveCsrfTokenValue(request, csrfToken);
		}
	}
}
