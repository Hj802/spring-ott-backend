package com.hj802.ott.user.service;

import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.user.dto.CredentialsRequest;
import com.hj802.ott.user.dto.UserResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

/**
 * JSON login and logout. Spring Security still verifies the password, changes the session ID and
 * rotates the CSRF token; this class only connects those steps for a controller-based login.
 */
@Service
public class AuthService {
  private final AuthenticationManager authenticationManager;
  private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
  private final SecurityContextRepository securityContextRepository;
  private final LogoutHandler logoutHandler;
  private final SecurityContextHolderStrategy contextHolder =
      SecurityContextHolder.getContextHolderStrategy();

  public AuthService(
      AuthenticationManager authenticationManager,
      SessionAuthenticationStrategy sessionAuthenticationStrategy,
      SecurityContextRepository securityContextRepository,
      LogoutHandler logoutHandler) {
    this.authenticationManager = authenticationManager;
    this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
    this.securityContextRepository = securityContextRepository;
    this.logoutHandler = logoutHandler;
  }

  public UserResponse login(
      CredentialsRequest credentials, HttpServletRequest request, HttpServletResponse response) {
    String username = CredentialRules.validate(credentials);
    Authentication authentication;
    try {
      authentication =
          authenticationManager.authenticate(
              UsernamePasswordAuthenticationToken.unauthenticated(
                  username, credentials.password()));
    } catch (BadCredentialsException exception) {
      // Unknown names are reported as bad credentials too, so both cases share one message.
      throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
    }
    sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
    SecurityContext context = contextHolder.createEmptyContext();
    context.setAuthentication(authentication);
    contextHolder.setContext(context);
    securityContextRepository.saveContext(context, request, response);
    return ((LoginUser) authentication.getPrincipal()).toResponse();
  }

  public void logout(HttpServletRequest request, HttpServletResponse response) {
    logoutHandler.logout(request, response, contextHolder.getContext().getAuthentication());
  }
}
