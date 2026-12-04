package com.symphony.bdk.core.auth.impl;

import static com.symphony.bdk.core.test.BdkRetryConfigTestHelper.ofMinimalInterval;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.auth.exception.AuthUnauthorizedException;
import com.symphony.bdk.core.test.BdkMockServer;
import com.symphony.bdk.core.test.BdkMockServerExtension;
import com.symphony.bdk.gen.api.model.Token;
import com.symphony.bdk.http.api.ApiRuntimeException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockserver.model.HttpRequest;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Test class for the {@link OboAuthenticatorCommonJwtImpl}.
 */
@ExtendWith(BdkMockServerExtension.class)
class OboAuthenticatorCommonJwtImplTest {

  private static final String APP_ID = "appId";
  private static final String OBO_RESPONSE = "{ \"token\": \"obo-session-token\", \"name\": \"sessionToken\" }";
  private static final String APP_AUTH_PATH = "/login/pubkey/app/authenticate";
  private static final long USER_ID = 1234L;
  private static final String USER_ID_PATH = "/login/pubkey/app/user/" + USER_ID + "/authenticate";
  private static final String USERNAME = "username";
  private static final String USERNAME_PATH = "/login/pubkey/app/username/" + USERNAME + "/authenticate";

  private BotAuthenticatorRsaImpl appAuthenticator;
  private String appSessionToken;

  @BeforeEach
  void init() {
    this.appAuthenticator = mock(BotAuthenticatorRsaImpl.class);
    this.appSessionToken = UUID.randomUUID().toString();
  }

  @Test
  void testAuthenticateByUserId(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    final String jwt = validJwt();
    final OboAuthenticatorCommonJwtImpl authenticator = authenticator(mockServer, "Bearer " + jwt);
    mockServer.onPost(USER_ID_PATH, res -> res.withBody(OBO_RESPONSE));

    final AuthSession session = authenticator.authenticateByUserId(USER_ID);

    assertThat(session).isInstanceOf(AuthSessionOboImpl.class);
    assertThat(((AuthSessionOboImpl) session).getAuthenticator()).isEqualTo(authenticator);
    assertThat(session.getSessionToken()).isEqualTo("obo-session-token");
    assertBearerRequests(mockServer, USER_ID_PATH, 1, jwt);
    assertThat(mockServer.retrieveRecordedRequests("POST", APP_AUTH_PATH)).isEmpty();
  }

  @Test
  void testAuthenticateByUsername(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    final String jwt = validJwt();
    final OboAuthenticatorCommonJwtImpl authenticator = authenticator(mockServer, "Bearer " + jwt);
    mockServer.onPost(USERNAME_PATH, res -> res.withBody(OBO_RESPONSE));

    final AuthSession session = authenticator.authenticateByUsername(USERNAME);

    assertThat(session).isInstanceOf(AuthSessionOboImpl.class);
    assertThat(session.getSessionToken()).isEqualTo("obo-session-token");
    assertBearerRequests(mockServer, USERNAME_PATH, 1, jwt);
    assertThat(mockServer.retrieveRecordedRequests("POST", APP_AUTH_PATH)).isEmpty();
  }

  @Test
  void testAppServiceAccountAuthenticatedLazilyOnceWithoutKeyManagerToken(final BdkMockServer mockServer)
      throws AuthUnauthorizedException {
    final String jwt = validJwt();
    final OboAuthenticatorCommonJwtImpl authenticator = authenticator(mockServer, "Bearer " + jwt);
    mockServer.onPost(USER_ID_PATH, res -> res.withBody(OBO_RESPONSE));

    verify(this.appAuthenticator, never()).retrieveSessionToken();

    authenticator.retrieveOboSessionTokenByUserId(USER_ID);
    authenticator.retrieveOboSessionTokenByUserId(USER_ID);

    verify(this.appAuthenticator, times(1)).retrieveSessionToken();
    verify(this.appAuthenticator, never()).retrieveKeyManagerToken();
    assertThat(authenticator.getAppSession().getSessionToken()).isEqualTo(this.appSessionToken);
    assertBearerRequests(mockServer, USER_ID_PATH, 2, jwt);
  }

  @Test
  void testAppServiceAccountUnauthorized(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    when(this.appAuthenticator.retrieveSessionToken()).thenThrow(new AuthUnauthorizedException("unauthorized"));
    final OboAuthenticatorCommonJwtImpl authenticator = new OboAuthenticatorCommonJwtImpl(ofMinimalInterval(1), APP_ID,
        mockServer.newApiClient("/login"), this.appAuthenticator);

    assertThrows(AuthUnauthorizedException.class, () -> authenticator.authenticateByUserId(USER_ID));
    assertThat(mockServer.retrieveRecordedRequests("POST", USER_ID_PATH)).isEmpty();
  }

  @Test
  void testUnprefixedJwtIsSentWithSingleBearerPrefix(final BdkMockServer mockServer)
      throws AuthUnauthorizedException {
    final String jwt = validJwt();
    final OboAuthenticatorCommonJwtImpl authenticator = authenticator(mockServer, jwt);
    mockServer.onPost(USER_ID_PATH, res -> res.withBody(OBO_RESPONSE));

    authenticator.retrieveOboSessionTokenByUserId(USER_ID);

    assertBearerRequests(mockServer, USER_ID_PATH, 1, jwt);
  }

  @Test
  void testExpiredJwtTriggersAppSessionRelogin(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    final String expiredJwt = jwt(Instant.now().minusSeconds(60).getEpochSecond());
    final String freshJwt = validJwt();
    when(this.appAuthenticator.retrieveSessionToken())
        .thenReturn(token("Bearer " + expiredJwt))
        .thenReturn(token("Bearer " + freshJwt));
    final OboAuthenticatorCommonJwtImpl authenticator = new OboAuthenticatorCommonJwtImpl(ofMinimalInterval(1), APP_ID,
        mockServer.newApiClient("/login"), this.appAuthenticator);
    mockServer.onPost(USER_ID_PATH, res -> res.withBody(OBO_RESPONSE));

    authenticator.retrieveOboSessionTokenByUserId(USER_ID);

    verify(this.appAuthenticator, times(2)).retrieveSessionToken();
    assertBearerRequests(mockServer, USER_ID_PATH, 1, freshJwt);
  }

  @Test
  void testExpiredJwtTriggersCommonJwtRefresh(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    final String expiredJwt = jwt(Instant.now().minusSeconds(60).getEpochSecond());
    final String freshJwt = validJwt();
    when(this.appAuthenticator.isCommonJwtEnabled()).thenReturn(true);
    when(this.appAuthenticator.retrieveSessionToken()).thenReturn(token("Bearer " + expiredJwt));
    // /idm/tokens returns an unprefixed JWT
    when(this.appAuthenticator.retrieveAuthorizationToken(this.appSessionToken)).thenReturn(freshJwt);
    final OboAuthenticatorCommonJwtImpl authenticator = new OboAuthenticatorCommonJwtImpl(ofMinimalInterval(1), APP_ID,
        mockServer.newApiClient("/login"), this.appAuthenticator);
    mockServer.onPost(USER_ID_PATH, res -> res.withBody(OBO_RESPONSE));

    authenticator.retrieveOboSessionTokenByUserId(USER_ID);

    verify(this.appAuthenticator, times(1)).retrieveSessionToken();
    verify(this.appAuthenticator, times(1)).retrieveAuthorizationToken(this.appSessionToken);
    assertBearerRequests(mockServer, USER_ID_PATH, 1, freshJwt);
  }

  @Test
  void testCommonJwtNotAvailable(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    final OboAuthenticatorCommonJwtImpl authenticator = authenticator(mockServer, null);
    mockServer.onPost(USER_ID_PATH, res -> res.withBody(OBO_RESPONSE));

    final UnsupportedOperationException ex = assertThrows(UnsupportedOperationException.class,
        () -> authenticator.authenticateByUserId(USER_ID));

    assertThat(ex.getMessage()).contains("App 2.0").contains("20.14");
    assertThat(mockServer.retrieveRecordedRequests("POST", USER_ID_PATH)).isEmpty();
  }

  @Test
  void testRefreshOboSessionRerunsBearerCall(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    final String jwt = validJwt();
    final OboAuthenticatorCommonJwtImpl authenticator = authenticator(mockServer, jwt);
    mockServer.onPost(USERNAME_PATH, res -> res.withBody(OBO_RESPONSE));

    final AuthSession session = authenticator.authenticateByUsername(USERNAME);
    session.refresh();

    assertBearerRequests(mockServer, USERNAME_PATH, 2, jwt);
    assertThat(mockServer.retrieveRecordedRequests("POST", APP_AUTH_PATH)).isEmpty();
  }

  @Test
  void testUnauthorizedByUserId(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    final OboAuthenticatorCommonJwtImpl authenticator = authenticator(mockServer, validJwt());
    mockServer.onPostFailed(401, USER_ID_PATH, res -> {});

    final AuthUnauthorizedException ex = assertThrows(AuthUnauthorizedException.class,
        () -> authenticator.retrieveOboSessionTokenByUserId(USER_ID));

    assertThat(ex.getMessage()).contains("user has not installed the app with ID : " + APP_ID);
  }

  @Test
  void testUnauthorizedByUsername(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    final OboAuthenticatorCommonJwtImpl authenticator = authenticator(mockServer, validJwt());
    mockServer.onPostFailed(401, USERNAME_PATH, res -> {});

    final AuthUnauthorizedException ex = assertThrows(AuthUnauthorizedException.class,
        () -> authenticator.retrieveOboSessionTokenByUsername(USERNAME));

    assertThat(ex.getMessage()).contains("user has not installed the app with ID : " + APP_ID);
  }

  @Test
  void testServerError(final BdkMockServer mockServer) throws AuthUnauthorizedException {
    final OboAuthenticatorCommonJwtImpl authenticator = authenticator(mockServer, validJwt());
    mockServer.onPostFailed(503, USER_ID_PATH, res -> {});

    assertThrows(ApiRuntimeException.class, () -> authenticator.retrieveOboSessionTokenByUserId(USER_ID));
  }

  private OboAuthenticatorCommonJwtImpl authenticator(BdkMockServer mockServer, String appJwt)
      throws AuthUnauthorizedException {
    when(this.appAuthenticator.retrieveSessionToken()).thenReturn(token(appJwt));
    return new OboAuthenticatorCommonJwtImpl(ofMinimalInterval(1), APP_ID, mockServer.newApiClient("/login"),
        this.appAuthenticator);
  }

  private static void assertBearerRequests(BdkMockServer mockServer, String path, int count, String jwt) {
    final List<HttpRequest> requests = mockServer.retrieveRecordedRequests("POST", path);
    assertThat(requests).hasSize(count);
    for (HttpRequest request : requests) {
      assertThat(request.getHeader("Authorization")).containsExactly("Bearer " + jwt);
      assertThat(request.containsHeader("sessionToken")).isFalse();
    }
  }

  private Token token(String authorizationToken) {
    final Token token = new Token();
    token.setToken(this.appSessionToken);
    token.setAuthorizationToken(authorizationToken);
    return token;
  }

  private static String validJwt() {
    return jwt(Instant.now().plusSeconds(300).getEpochSecond());
  }

  private static String jwt(long expirationDate) {
    final Base64.Encoder encoder = Base64.getEncoder().withoutPadding();
    final String header = encoder.encodeToString("{\"alg\":\"RS256\"}".getBytes(StandardCharsets.UTF_8));
    final String payload = encoder.encodeToString(
        ("{\"sub\":\"appId\",\"exp\":" + expirationDate + ",\"nonce\":\"" + UUID.randomUUID() + "\"}")
            .getBytes(StandardCharsets.UTF_8));
    return header + "." + payload + ".signature";
  }
}
