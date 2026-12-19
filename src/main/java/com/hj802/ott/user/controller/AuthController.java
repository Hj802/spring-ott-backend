package com.hj802.ott.user.controller;

import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.user.dto.CredentialsRequest;
import com.hj802.ott.user.dto.CsrfTokenResponse;
import com.hj802.ott.user.dto.UserResponse;
import com.hj802.ott.user.service.AuthService;
import com.hj802.ott.user.service.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
  private final AuthService authService;

  public AuthController(AuthService authService) {
    this.authService = authService;
  }

  /** Reading the token creates the session-backed token when the session has none yet. */
  @GetMapping("/csrf")
  public CsrfTokenResponse csrf(CsrfToken token) {
    return new CsrfTokenResponse(token.getHeaderName(), token.getToken());
  }

  @PostMapping("/login")
  public UserResponse login(
      @RequestBody CredentialsRequest credentials,
      @AuthenticationPrincipal LoginUser current,
      HttpServletRequest request,
      HttpServletResponse response) {
    if (current != null) {
      throw new ApiException(ErrorCode.ALREADY_AUTHENTICATED);
    }
    return authService.login(credentials, request, response);
  }

  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout(HttpServletRequest request, HttpServletResponse response) {
    authService.logout(request, response);
  }
}
