package com.aitravel.backend.security;

import java.net.URL;
import java.security.Key;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.RemoteJWKSet;
import com.nimbusds.jose.proc.JWSKeySelector;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.ConfigurableJWTProcessor;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;

/**
 * 认证边界（D-003/D-004）：客户端只直连 Supabase Auth；业务 API 只接受 Supabase 签发、
 * 经本地/云端 JWKS 验签的 JWT，并以 {@code sub} 作为用户标识。
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
			.cors(Customizer.withDefaults())
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/actuator/health", "/api/health").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/notes/**").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/uploads/**").permitAll()
				.anyRequest().authenticated())
			.oauth2ResourceServer(resource -> resource.jwt(Customizer.withDefaults()))
			.exceptionHandling(exception -> exception.authenticationEntryPoint((request, response, authException) -> {
				org.slf4j.LoggerFactory.getLogger(SecurityConfig.class)
					.debug("拒绝未认证请求: {} {} - {}", request.getMethod(), request.getRequestURI(), authException.toString());
				response.setStatus(401);
				response.setCharacterEncoding("UTF-8");
				response.setContentType("application/json;charset=UTF-8");
				response.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"请先登录\"}");
			}));
		return http.build();
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource(
			@Value("${app.cors.allowed-origins}") String allowedOrigins) {
		CorsConfiguration configuration = new CorsConfiguration();
		List<String> origins = Arrays.stream(allowedOrigins.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
		configuration.setAllowedOrigins(origins);
		configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
		configuration.setExposedHeaders(List.of("WWW-Authenticate"));
		configuration.setAllowCredentials(false);
		configuration.setMaxAge(3600L);
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", configuration);
		return source;
	}

	/**
	 * 使用 Supabase JWKS（非对称签名密钥）校验签名与有效期，并校验 audience。
	 * Supabase 默认使用 ES256，因此不能用只支持 RS256 的 {@code NimbusJwtDecoder.withJwkSetUri}；
	 * 这里通过 JWKS 源 + 按令牌算法选择密钥的处理器，同时兼容 ES256 与 RS256。
	 */
	@Bean
	JwtDecoder jwtDecoder(@Value("${supabase.jwt.jwk-set-uri}") String jwkSetUri,
			@Value("${supabase.jwt.audience}") String audience) throws Exception {
		JWKSource<SecurityContext> jwkSource = new RemoteJWKSet<>(new URL(jwkSetUri));
		ConfigurableJWTProcessor<SecurityContext> jwtProcessor = new DefaultJWTProcessor<>();
		jwtProcessor.setJWSKeySelector(new MultiAlgorithmKeySelector(jwkSource));
		// 时间戳与 audience 由 Spring 的 OAuth2TokenValidator 统一校验
		jwtProcessor.setJWTClaimsSetVerifier((claims, context) -> {
		});
		NimbusJwtDecoder decoder = new NimbusJwtDecoder(jwtProcessor);
		OAuth2TokenValidator<Jwt> validator = jwt -> {
			OAuth2TokenValidatorResult timestamp = new JwtTimestampValidator().validate(jwt);
			if (timestamp.hasErrors()) {
				return timestamp;
			}
			if (!hasAudience(jwt, audience)) {
				return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "无效的访问令牌", null));
			}
			return OAuth2TokenValidatorResult.success();
		};
		decoder.setJwtValidator(validator);
		return decoder;
	}

	/**
	 * 按令牌 header 中的 alg 选择匹配的 JWK（Supabase 使用 ES256，也兼容 RS256）。
	 */
	private static final class MultiAlgorithmKeySelector implements JWSKeySelector<SecurityContext> {

		private final JWKSource<SecurityContext> jwkSource;

		private MultiAlgorithmKeySelector(JWKSource<SecurityContext> jwkSource) {
			this.jwkSource = jwkSource;
		}

		@Override
		public List<Key> selectJWSKeys(com.nimbusds.jose.JWSHeader header, SecurityContext context)
				throws KeySourceException {
			JWSAlgorithm algorithm = header.getAlgorithm();
			if (algorithm == null) {
				return Collections.emptyList();
			}
			return new JWSVerificationKeySelector<>(algorithm, jwkSource).selectJWSKeys(header, context);
		}
	}

	private boolean hasAudience(Jwt jwt, String audience) {
		Object aud = jwt.getClaim("aud");
		if (aud instanceof Collection<?> values) {
			return values.stream().anyMatch(audience::equals);
		}
		return audience.equals(aud);
	}
}
