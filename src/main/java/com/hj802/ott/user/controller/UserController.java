package com.hj802.ott.user.controller;

import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.user.dto.CredentialsRequest;
import com.hj802.ott.user.dto.UserResponse;
import com.hj802.ott.user.service.LoginUser;
import com.hj802.ott.user.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UserController {
  private final UserService userService;

  public UserController(UserService userService) {
    this.userService = userService;
  }

  /** Creates a USER account. The caller stays logged out until it calls the login API. */
  @PostMapping("/api/users")
  @ResponseStatus(HttpStatus.CREATED)
  public UserResponse signUp(
      @RequestBody CredentialsRequest credentials, @AuthenticationPrincipal LoginUser current) {
    if (current != null) {
      throw new ApiException(ErrorCode.ALREADY_AUTHENTICATED);
    }
    return userService.signUp(credentials);
  }

  @GetMapping("/api/me")
  public UserResponse me(@AuthenticationPrincipal LoginUser current) {
    return current.toResponse();
  }
}
