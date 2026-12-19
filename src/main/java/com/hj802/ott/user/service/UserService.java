package com.hj802.ott.user.service;

import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.user.dto.CredentialsRequest;
import com.hj802.ott.user.dto.UserResponse;
import com.hj802.ott.user.entity.User;
import com.hj802.ott.user.repository.UserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UserService {
  private static final String USERNAME_UNIQUE_KEY = "uq_users_username";

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;

  public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
    this.userRepository = userRepository;
    this.passwordEncoder = passwordEncoder;
  }

  /**
   * Sign-up is a single INSERT, so the repository transaction is the boundary. Duplicates are
   * detected by the case-insensitive UNIQUE key instead of a prior SELECT, which also covers two
   * concurrent requests for the same name.
   */
  public UserResponse signUp(CredentialsRequest request) {
    String username = CredentialRules.validate(request);
    User user = User.signUp(username, passwordEncoder.encode(request.password()));
    try {
      User saved = userRepository.saveAndFlush(user);
      return new UserResponse(saved.getId(), saved.getUsername(), saved.getRole());
    } catch (DataIntegrityViolationException exception) {
      if (isUsernameConflict(exception)) {
        throw new ApiException(ErrorCode.USERNAME_TAKEN);
      }
      throw exception;
    }
  }

  private static boolean isUsernameConflict(DataIntegrityViolationException exception) {
    for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation) {
        String name = violation.getConstraintName();
        return name != null && name.endsWith(USERNAME_UNIQUE_KEY);
      }
    }
    return false;
  }
}
