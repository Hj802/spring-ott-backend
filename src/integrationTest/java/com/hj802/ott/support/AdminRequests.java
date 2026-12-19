package com.hj802.ott.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.net.URI;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Requests as a logged-in ADMIN with the CSRF token in the header, as the real client sends it (the
 * {@code _csrf} query parameter would be rejected as an unknown parameter).
 */
public final class AdminRequests {
  private final MockMvc mvc;
  private final UserDetails admin;

  public AdminRequests(MockMvc mvc, UserDetails admin) {
    this.mvc = mvc;
    this.admin = admin;
  }

  public MockHttpServletResponse get(String path) throws Exception {
    return perform(request(HttpMethod.GET, URI.create(path)));
  }

  /** JSON body request; {@code body} null sends no body and no Content-Type. */
  public MockHttpServletResponse send(HttpMethod method, String path, String body)
      throws Exception {
    MockHttpServletRequestBuilder builder =
        request(method, URI.create(path)).with(csrf().asHeader());
    if (body != null) {
      builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }
    return perform(builder);
  }

  private MockHttpServletResponse perform(MockHttpServletRequestBuilder builder) throws Exception {
    return mvc.perform(builder.with(user(admin))).andReturn().getResponse();
  }
}
