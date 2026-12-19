package com.hj802.ott.user.service;

import com.hj802.ott.user.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Loads an account by the already normalized username for the login authentication manager. */
@Service
public class LoginUserDetailsService implements UserDetailsService {
  private final UserRepository userRepository;

  public LoginUserDetailsService(UserRepository userRepository) {
    this.userRepository = userRepository;
  }

  @Override
  public UserDetails loadUserByUsername(String username) {
    return userRepository
        .findByUsername(username)
        .map(LoginUser::new)
        .orElseThrow(() -> new UsernameNotFoundException("unknown account"));
  }
}
