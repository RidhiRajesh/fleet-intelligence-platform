package com.fleetintelligence.auth;

import com.fleetintelligence.config.SecurityConfig;
import com.fleetintelligence.user.UserRole;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "app.session.cookie-secure=true")
class AuthControllerCsrfTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    void csrfEndpointIssuesJsReadableCookieWithSameSiteLaxAndConfiguredSecureFlag() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isNoContent())
                .andReturn();

        Cookie csrfCookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrfCookie).isNotNull();
        assertThat(csrfCookie.getValue()).isNotBlank();
        assertThat(csrfCookie.isHttpOnly()).isFalse();
        assertThat(csrfCookie.getPath()).isEqualTo("/");
        assertThat(csrfCookie.getSecure()).isTrue();
        // On Servlet 6.0+, CookieCsrfTokenRepository sets SameSite via Jakarta Cookie.setAttribute
        assertThat(csrfCookie.getAttribute("SameSite")).isEqualTo("Lax");

        String setCookieHeader = result.getResponse().getHeader("Set-Cookie");
        assertThat(setCookieHeader).isNotNull();
        assertThat(setCookieHeader).containsIgnoringCase("Secure");
    }

    @Test
    void loginWithoutCsrfTokenIsForbidden() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"manager@fleetapp.local\",\"password\":\"StrongPass123!\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Access denied"));
    }

    @Test
    void successfulLoginInvalidatesPreviousCsrfTokenAndNextCsrfFetchIssuesFreshToken() throws Exception {
        String rawPassword = "StrongPass123!";
        String encoded = passwordEncoder.encode(rawPassword);
        DatabaseUserDetailsService.FleetUserPrincipal principal =
                new DatabaseUserDetailsService.FleetUserPrincipal(
                        1L, "manager@fleetapp.local", encoded, UserRole.MANAGER, true
                );
        when(userDetailsService.loadUserByUsername("manager@fleetapp.local")).thenReturn(principal);

        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isNoContent())
                .andReturn();
        Cookie initialCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(initialCookie).isNotNull();
        String initialToken = initialCookie.getValue();

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .cookie(initialCookie)
                        .header("X-XSRF-TOKEN", initialToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"manager@fleetapp.local\",\"password\":\"" + rawPassword + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("manager@fleetapp.local"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        Cookie postLoginCookie = loginResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(postLoginCookie).isNotNull();
        assertThat(postLoginCookie.getMaxAge()).isZero();

        MvcResult refreshedCsrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isNoContent())
                .andReturn();
        Cookie refreshedCookie = refreshedCsrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(refreshedCookie).isNotNull();
        assertThat(refreshedCookie.getValue()).isNotBlank();
        assertThat(refreshedCookie.getValue()).isNotEqualTo(initialToken);
    }
}
