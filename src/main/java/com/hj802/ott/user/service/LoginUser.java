package com.hj802.ott.user.service;

import com.hj802.ott.user.dto.UserResponse;
import com.hj802.ott.user.entity.User;
import com.hj802.ott.user.entity.UserRole;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * Principal kept in the session. It holds only id, username and role after login; the password hash
 * is erased by the authentication manager so it is not serialized into the session.
 */
public final class LoginUser implements UserDetails, CredentialsContainer {
  private static final long serialVersionUID = 1L;

  private final long id;
  private final String username;
  private final UserRole role;
  private String passwordHash;

  LoginUser(User user) {
    this.id = user.getId();
    this.username = user.getUsername();
    this.role = user.getRole();
    this.passwordHash = user.getPasswordHash();
  }

  public long id() {
    return id;
  }

  public UserRole role() {
    return role;
  }

  public UserResponse toResponse() {
    return new UserResponse(id, username, role);
  }

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
  }

  @Override
  public String getPassword() {
    return passwordHash;
  }

  @Override
  public String getUsername() {
    return username;
  }

  @Override
  public void eraseCredentials() {
    passwordHash = null;
  }
}
