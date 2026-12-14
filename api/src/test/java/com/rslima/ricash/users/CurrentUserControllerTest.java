package com.rslima.ricash.users;

import com.rslima.ricash.configuration.SecurityConfiguration;
import com.rslima.ricash.testsupport.WebTestConfiguration;
import com.toedter.spring.hateoas.jsonapi.JsonApiMediaTypeConfiguration;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static com.rslima.ricash.testsupport.WebTestConfiguration.NOW;
import static com.rslima.ricash.testsupport.WebTestConfiguration.adminJwtFor;
import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

    // --- Sign-in methods ---

    private static final String OTHER_TOKEN = "other-token";

    private void givenOtherSignIn(Instant issuedAt) {
        doReturn(Jwt.withTokenValue(OTHER_TOKEN)
                .header("alg", "none")
                .subject("google-oauth2|999")
                .issuedAt(issuedAt)
                .claim("preferred_username", "someone@example.com")
                .build()).when(jwtDecoder).decode(OTHER_TOKEN);
    }

    private org.springframework.test.web.servlet.ResultActions link(String body) throws Exception {
        return mockMvc.perform(post("/v1/me/sign-in-methods")
                .with(jwtFor("auth0|someone"))
                .contentType("application/json")
                .accept(JSON_API_VALUE)
                .content(body));
    }

    @Test
    void signInMethods_listsThem_numberingARepeatedConnection() throws Exception {
        when(userService.signInMethods("auth0|someone")).thenReturn(List.of(
                new SignInMethod("auth0", "Username-Password-Authentication", false),
                new SignInMethod("google-oauth2", "google-oauth2", true),
                new SignInMethod("google-oauth2", "google-oauth2", true)));

        mockMvc.perform(get("/v1/me/sign-in-methods").with(jwtFor("auth0|someone")).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].type", is("sign-in-methods")))
                .andExpect(jsonPath("$.data[0].id", is("Username-Password-Authentication")))
                .andExpect(jsonPath("$.data[0].attributes.provider", is("auth0")))
                .andExpect(jsonPath("$.data[0].attributes.social", is(false)))
                .andExpect(jsonPath("$.data[1].id", is("google-oauth2")))
                .andExpect(jsonPath("$.data[1].attributes.social", is(true)))
                .andExpect(jsonPath("$.data[2].id", is("google-oauth2-2")));
    }

    @Test
    void link_withAFreshTokenOfTheOtherSignIn_linksItToTheCaller() throws Exception {
        givenOtherSignIn(NOW.minusSeconds(30));

        link("{\"accessToken\":\"" + OTHER_TOKEN + "\"}").andExpect(status().isNoContent());

        verify(userService).linkSignInMethod("auth0|someone", "google-oauth2|999", "someone@example.com");
    }

    @Test
    void link_withATokenIssuedOverTenMinutesAgo_is400() throws Exception {
        givenOtherSignIn(NOW.minus(CurrentUserController.LINK_TOKEN_MAX_AGE).minusSeconds(1));

        link("{\"accessToken\":\"" + OTHER_TOKEN + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].detail", is("The other sign-in is too old to link; sign in with it again.")));

        verify(userService, never()).linkSignInMethod(any(), any(), any());
    }

    @Test
    void link_withATokenThatFailsVerification_is400() throws Exception {
        doThrow(new BadJwtException("An error occurred while attempting to decode the Jwt"))
                .when(jwtDecoder).decode(OTHER_TOKEN);

        link("{\"accessToken\":\"" + OTHER_TOKEN + "\"}").andExpect(status().isBadRequest());

        verify(userService, never()).linkSignInMethod(any(), any(), any());
    }

    @Test
    void link_withoutAToken_is400() throws Exception {
        link("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].source.pointer", is("/data/attributes/accessToken")));
    }

    @Test
    void link_refusedByTheIdentityProvider_is409() throws Exception {
        givenOtherSignIn(NOW.minusSeconds(30));
        doThrow(new SignInMethodNotLinkableException())
                .when(userService).linkSignInMethod(any(), any(), any());

        link("{\"accessToken\":\"" + OTHER_TOKEN + "\"}").andExpect(status().isConflict());
    }
}
