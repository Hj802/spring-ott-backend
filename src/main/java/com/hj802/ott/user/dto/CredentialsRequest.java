package com.hj802.ott.user.dto;

/** Sign-up and login body. Values are checked by the service so null and format errors agree. */
public record CredentialsRequest(String username, String password) {
  @Override
  public String toString() {
    return "CredentialsRequest[username=" + username + ", password=<hidden>]";
  }
}
