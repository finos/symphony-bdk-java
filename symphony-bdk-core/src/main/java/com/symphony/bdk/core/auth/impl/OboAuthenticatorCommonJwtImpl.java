package com.symphony.bdk.core.auth.impl;

import static com.symphony.bdk.core.auth.impl.OAuthentication.BEARER_AUTH;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.auth.exception.AuthUnauthorizedException;
import com.symphony.bdk.core.config.model.BdkRetryConfig;
import com.symphony.bdk.gen.api.AuthenticationApi;
import com.symphony.bdk.http.api.ApiClient;
import com.symphony.bdk.http.api.ApiException;

import lombok.extern.slf4j.Slf4j;
import org.apiguardian.api.API;

import java.util.regex.Pattern;

/**
 * OBO authenticator implementation for App 2.0, i.e. an app backed by its own service account.
 * <p>
 * The app service account is authenticated with the app credentials ({@code pubkey/authenticate} or certificate
 * authentication), on first use. Its Common JWT is then used as bearer token on the
 * {@code pubkey/app/user/{uid}/authenticate} and {@code pubkey/app/username/{username}/authenticate} endpoints: no
 * app session token is retrieved ({@code pubkey/app/authenticate} is never called).
 */
@Slf4j
@API(status = API.Status.INTERNAL)
public class OboAuthenticatorCommonJwtImpl implements OboSessionTokenProvider {

  private static final String BEARER_PREFIX = "Bearer ";
  private static final Pattern BEARER_PREFIX_PATTERN = Pattern.compile("^Bearer\\s+", Pattern.CASE_INSENSITIVE);

  private final String appId;
  private final AuthSessionImpl appSession;
  private final AuthenticationApi authenticationApi;
  private final AuthenticationRetry<String> authenticationRetry;

  /**
   * @param retryConfig                    the retry configuration.
   * @param appId                          the App 2.0 identifier.
   * @param loginApiClient                 a login {@link ApiClient} dedicated to this authenticator, an enforced
   *                                       bearer authentication scheme is registered on it.
   * @param appServiceAccountAuthenticator the authenticator of the app service account.
   */
  public OboAuthenticatorCommonJwtImpl(BdkRetryConfig retryConfig, String appId, ApiClient loginApiClient,
      AbstractBotAuthenticator appServiceAccountAuthenticator) {
    this.appId = appId;
    // the app session is only used for its Common JWT, no need for a KM token
    this.appSession = new AuthSessionImpl(appServiceAccountAuthenticator, false);
    this.authenticationRetry = new AuthenticationRetry<>(retryConfig);

    // removes the sessionToken header and sets the Authorization one with the app Common JWT
    loginApiClient.getAuthentications().put(BEARER_AUTH, new OAuthentication(this::getBearerToken));
    loginApiClient.addEnforcedAuthenticationScheme(BEARER_AUTH);
    this.authenticationApi = new AuthenticationApi(loginApiClient);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public AuthSession authenticateByUsername(String username) throws AuthUnauthorizedException {
    AuthSession authSession = new AuthSessionOboImpl(this, username);
    authSession.refresh();
    return authSession;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public AuthSession authenticateByUserId(Long userId) throws AuthUnauthorizedException {
    AuthSession authSession = new AuthSessionOboImpl(this, userId);
    authSession.refresh();
    return authSession;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public String retrieveOboSessionTokenByUserId(Long userId) throws AuthUnauthorizedException {
    final String appSessionToken = ensureCommonJwtAvailable();

    final String unauthorizedErrorMessage = "Unable to authenticate on-behalf-of user with ID '" + userId + "'. "
        + "It usually happens when the user has not installed the app with ID : " + appId;

    // the sessionToken argument is required by the generated API but is removed by the bearer authentication scheme
    return authenticationRetry.executeAndRetry("OboAuthenticatorCommonJwtImpl.retrieveOboSessionTokenByUserId",
        getBasePath(),
        () -> authenticationApi.pubkeyAppUserUserIdAuthenticatePost(appSessionToken, userId).getToken(),
        unauthorizedErrorMessage);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public String retrieveOboSessionTokenByUsername(String username) throws AuthUnauthorizedException {
    final String appSessionToken = ensureCommonJwtAvailable();

    final String unauthorizedErrorMessage =
        "Unable to authenticate on-behalf-of user with username '" + username + "'. "
            + "It usually happens when the user has not installed the app with ID : " + appId;

    // the sessionToken argument is required by the generated API but is removed by the bearer authentication scheme
    return authenticationRetry.executeAndRetry("OboAuthenticatorCommonJwtImpl.retrieveOboSessionTokenByUsername",
        getBasePath(),
        () -> authenticationApi.pubkeyAppUsernameUsernameAuthenticatePost(appSessionToken, username).getToken(),
        unauthorizedErrorMessage);
  }

  /**
   * Authenticates the app service account if not done yet, and reads its Common JWT before calling the OBO
   * endpoint, so that it is refreshed if it is about to expire and a clear error is raised if the pod does not
   * provide it.
   *
   * @return the app service account session token.
   */
  private String ensureCommonJwtAvailable() throws AuthUnauthorizedException {
    getCommonJwt();
    return this.appSession.getSessionToken();
  }

  private synchronized String getCommonJwt() throws AuthUnauthorizedException {
    if (this.appSession.getSessionToken() == null) {
      this.appSession.refresh();
    }
    try {
      return this.appSession.getAuthorizationToken();
    } catch (UnsupportedOperationException e) {
      throw new UnsupportedOperationException("App 2.0 OBO authentication for app with ID : " + appId
          + " requires the app service account Common JWT, which is not available in your pod: "
          + "SBE version should be at least 20.14.", e);
    }
  }

  private String getBearerToken() throws ApiException {
    final String jwt;
    try {
      jwt = getCommonJwt();
    } catch (AuthUnauthorizedException e) {
      throw new ApiException(401, e);
    }
    return BEARER_PREFIX + BEARER_PREFIX_PATTERN.matcher(jwt).replaceFirst("");
  }

  private String getBasePath() {
    return this.authenticationApi.getApiClient().getBasePath();
  }

  /**
   * This method is only visible for testing.
   */
  protected AuthSessionImpl getAppSession() {
    return this.appSession;
  }
}
