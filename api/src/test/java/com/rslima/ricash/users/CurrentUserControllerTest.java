package com.rslima.ricash.users;

import com.rslima.ricash.configuration.SecurityConfiguration;
import com.rslima.ricash.testsupport.WebTestConfiguration;
import com.toedter.spring.hateoas.jsonapi.JsonApiMediaTypeConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static com.rslima.ricash.testsupport.WebTestConfiguration.adminJwtFor;
import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CurrentUserController.class)
@ImportAutoConfiguration(JsonApiMediaTypeConfiguration.class)
@Import({WebTestConfiguration.class, SecurityConfiguration.class})
class CurrentUserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private UserService userService;

    @Test
    void deleteMe_deletesTheCallersAccount() throws Exception {
        mockMvc.perform(delete("/v1/me").with(jwtFor("auth0|someone")))
                .andExpect(status().isNoContent());

        verify(userService).deleteUser("auth0|someone");
    }

    @Test
    void deleteMe_identityProviderFailure_isAServerError() throws Exception {
        doThrow(new IdentityProviderException("Identity provider DELETE failed: status 503"))
                .when(userService).deleteUser("auth0|someone");

        mockMvc.perform(delete("/v1/me").with(jwtFor("auth0|someone")).accept(JSON_API_VALUE))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.errors[0].detail", is("An unexpected error occurred")));
    }

    /**
     * Through a real bearer header, so the token goes through
     * SecurityConfiguration's own converter: the user id is the subject,
     * never the (email-valued) preferred_username.
     */
    @Test
    void me_isTheTokensSubject() throws Exception {
        when(jwtDecoder.decode("token")).thenReturn(Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("auth0|64f0c0ffee")
                .claim("preferred_username", "someone@example.com")
                .build());

        mockMvc.perform(get("/v1/me").header("Authorization", "Bearer token").accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id", is("auth0|64f0c0ffee")));
    }

    @Test
    void me_admin() throws Exception {
        mockMvc.perform(get("/v1/me").with(adminJwtFor("boss")).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type", is("users")))
                .andExpect(jsonPath("$.data.id", is("boss")))
                .andExpect(jsonPath("$.data.attributes.admin", is(true)));
    }

    @Test
    void me_regularUser() throws Exception {
        mockMvc.perform(get("/v1/me").with(jwtFor("someone")).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id", is("someone")))
                .andExpect(jsonPath("$.data.attributes.admin", is(false)));
    }

    @Test
    void me_withoutAuthentication_isUnauthorized() throws Exception {
        mockMvc.perform(get("/v1/me").accept(JSON_API_VALUE))
                .andExpect(status().isUnauthorized());
    }
}
