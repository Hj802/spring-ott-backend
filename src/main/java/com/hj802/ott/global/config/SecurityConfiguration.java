package com.hj802.ott.global.config;

import com.hj802.ott.global.exception.ApiErrorWriter;
import com.hj802.ott.global.exception.ErrorCode;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.logout.CompositeLogoutHandler;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfLogoutHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Session cookie authentication with session-stored CSRF tokens (docs/design/api.md sections 2-3).
 * Only health, the CSRF token and anonymous sign-up/login are public; other API paths need login,
 * admin paths need ADMIN, and everything else stays denied.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {
  private static final PathPatternRequestMatcher.Builder PATHS =
      PathPatternRequestMatcher.withDefaults();
  private static final RequestMatcher PUBLIC =
      new OrRequestMatcher(
          PATHS.matcher(HttpMethod.GET, "/actuator/health"),
          PATHS.matcher(HttpMethod.GET, "/api/auth/csrf"),
          PATHS.matcher(HttpMethod.POST, "/api/users"),
          PATHS.matcher(HttpMethod.POST, "/api/auth/login"));
  private static final RequestMatcher ADMIN = PATHS.matcher("/api/admin/**");
  private static final RequestMatcher API = PATHS.matcher("/api/**");
  private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";

  private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      CsrfTokenRepository csrfTokenRepository,
      SecurityContextRepository securityContextRepository,
      ApiErrorWriter errorWriter)
      throws Exception {
    return http.csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository))
        .securityContext(context -> context.securityContextRepository(securityContextRepository))
        .requestCache(AbstractHttpConfigurer::disable)
        // Logout is an authenticated controller endpoint so an anonymous call gets 401, not 204.
        .logout(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(
            requests ->
                requests
                    .requestMatchers(PUBLIC)
                    .permitAll()
                    .requestMatchers(ADMIN)
                    .hasRole("ADMIN")
                    .requestMatchers(API)
                    .authenticated()
                    .anyRequest()
                    .denyAll())
        .exceptionHandling(
            exceptions ->
                exceptions
                    .authenticationEntryPoint(
                        (request, response, exception) ->
                            errorWriter.write(response, ErrorCode.AUTHENTICATION_REQUIRED))
                    .accessDeniedHandler(accessDeniedHandler(errorWriter)))
        .build();
  }

  /**
   * The CSRF filter runs before authorization, so a missing token can surface first. The contract
   * puts "not logged in" (401) and "not ADMIN" (403 FORBIDDEN) ahead of CSRF_INVALID on protected
   * paths, so the decision is made here from the request path and the current authentication.
   */
  private AccessDeniedHandler accessDeniedHandler(ApiErrorWriter errorWriter) {
    return (request, response, exception) -> {
      if (!(exception instanceof CsrfException)) {
        errorWriter.write(response, ErrorCode.FORBIDDEN);
        return;
      }
      Authentication authentication =
          SecurityContextHolder.getContextHolderStrategy().getContext().getAuthentication();
      boolean anonymous = authentication == null || trustResolver.isAnonymous(authentication);
      if (!PUBLIC.matches(request) && anonymous) {
        errorWriter.write(response, ErrorCode.AUTHENTICATION_REQUIRED);
      } else if (ADMIN.matches(request) && !isAdmin(authentication)) {
        errorWriter.write(response, ErrorCode.FORBIDDEN);
      } else {
        errorWriter.write(response, ErrorCode.CSRF_INVALID);
      }
    };
  }

  private static boolean isAdmin(Authentication authentication) {
    return authentication != null
        && authentication.getAuthorities().stream()
            .anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
  }

  @Bean
  CsrfTokenRepository csrfTokenRepository() {
    return new HttpSessionCsrfTokenRepository();
  }

  @Bean
  SecurityContextRepository securityContextRepository() {
    return new DelegatingSecurityContextRepository(
        new RequestAttributeSecurityContextRepository(),
        new HttpSessionSecurityContextRepository());
  }

  /** Session fixation protection and CSRF token rotation for the JSON login endpoint. */
  @Bean
  SessionAuthenticationStrategy sessionAuthenticationStrategy(
      CsrfTokenRepository csrfTokenRepository) {
    return new CompositeSessionAuthenticationStrategy(
        List.of(
            new ChangeSessionIdAuthenticationStrategy(),
            new CsrfAuthenticationStrategy(csrfTokenRepository)));
  }

  @Bean
  LogoutHandler logoutHandler(
      CsrfTokenRepository csrfTokenRepository,
      SecurityContextRepository securityContextRepository,
      @Value("${server.servlet.session.cookie.name}") String sessionCookieName) {
    SecurityContextLogoutHandler contextLogout = new SecurityContextLogoutHandler();
    contextLogout.setSecurityContextRepository(securityContextRepository);
    return new CompositeLogoutHandler(
        new CsrfLogoutHandler(csrfTokenRepository),
        contextLogout,
        new CookieClearingLogoutHandler(sessionCookieName));
  }

  /** BCrypt default cost; the cost is to be chosen after measuring login cost (api.md). */
  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  AuthenticationManager authenticationManager(
      UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
    provider.setPasswordEncoder(passwordEncoder);
    return new ProviderManager(provider);
  }
}
