# Design

## Context

See [proposal.md](proposal.md) for motivation. Facts that shape the approach:

**Pod behavior (probed on ai-s6, App 2.0 bot `tibot`, OBO target a real `NORMAL` user):**
- `POST /login/pubkey/authenticate` returns `token` (session) and `authorizationToken`
  (Common JWT, already prefixed with `Bearer `). `tibot` has role
  `APP_SERVICE_ACCOUNT` and its Common JWT carries `policy_id: "app"`.
- `POST /login/idm/tokens` returns `access_token` (Common JWT, **no** prefix,
  `expires_in: 300`).
- `pubkey/app/user/{uid}/authenticate` and `pubkey/app/username/{username}/authenticate`
  with `Authorization: Bearer <commonJwt>` return 200, and the returned OBO session acts
  as the target user (checked with `/pod/v2/sessioninfo`). This works with both the
  initial and the `/idm/tokens`-refreshed JWT. The bot session token in the
  `sessionToken` header also works.
- `/login/v1/pubkey/app/authenticate/extensionApp` rejects every Common-JWT variant
  (bearer header, JWT as `authToken`, `sessionToken` header).

**Current code:**
- `AbstractOboAuthenticator` always calls `retrieveAppSessionToken()`
  (`pubkey/app/authenticate`), then passes that token as the `sessionToken` header of the
  generated `AuthenticationApi.pubkeyAppUser*AuthenticatePost(sessionToken, …)`.
- `AuthSessionOboImpl` is hard-wired to `OboAuthenticatorRsaImpl`;
  `AuthSessionOboCertImpl` to the cert impl.
- `SymphonyBdk` builds the OBO and extension app authenticators **before** the bot is
  authenticated, both gated on `config.isOboConfigured()`.
- The bot `AuthSessionImpl` already holds the Common JWT and refreshes it on access
  (package-private `getAuthorizationToken()`, used by `OAuthSession`). When
  `commonJwt.enabled` is false the refresh re-authenticates the bot; when true it uses
  `/idm/tokens`.
- `OAuthentication` (an `Authentication` scheme) removes the `sessionToken` header and sets
  `Authorization` from a supplier. It is how the pod client sends the Common JWT today.
- `ServiceFactory` and Spring `BdkCoreConfig.podApiClient` throw when
  `commonJwt.enabled` and OBO are both configured, because a shared pod client with an
  enforced bot bearer would override OBO session tokens.

## Goals / Non-Goals

**Goals:**
- Declare an App 2.0 app with `app: { appId, type: "2.0" }` and no app key.
- OBO for App 2.0 uses the bot's Common JWT as bearer and never calls
  `pubkey/app/authenticate`.
- Fail at startup when App 2.0 is declared without a bot.
- No change for `app.type` absent or `"1.0"`.

**Non-Goals:**
- Circle of Trust / extension app authentication with the Common JWT (contract unknown;
  revisit in a separate change once the platform publishes it).
- Lifting the `commonJwt.enabled` + OBO guard in `ServiceFactory` / `BdkCoreConfig`. App
  2.0 OBO does not need `commonJwt.enabled`, because the bot session holds a Common JWT
  either way.
- Changing the bot's own authentication or refresh behavior.

## Decisions

### 1. `app.type` as a plain string (`"1.0"` default, `"2.0"`)
Matches the platform's "App 2.0" naming and leaves room for later values. A `String`
rather than an enum so an unknown value does not break config parsing; it logs a warning
and falls back to `"1.0"`. Helper: `BdkExtAppConfig.isAppV2()`.
Alternative considered: `linkedToBot: true`. Rejected by the user.

### 2. New `OboAuthenticatorCommonJwtImpl` backed by the bot `AuthSession`
A new `OboAuthenticator` implementation in `com.symphony.bdk.core.auth.impl` that takes
the retry config, `appId`, a login `ApiClient` and the bot `AuthSessionImpl`:
- It builds its own login `ApiClient` (`apiClientFactory.getLoginClient()` returns a new
  instance each call) and registers `OAuthentication` as an enforced scheme, with a
  supplier that returns `"Bearer " + <bot Common JWT without prefix>`. The generated
  `pubkeyAppUser*AuthenticatePost(sessionToken, …)` calls stay unchanged; the
  `sessionToken` argument (the bot session token, which the pod also accepts) is removed
  by `OAuthentication` before sending. This reuses the same mechanism as the pod client
  and keeps all generated code untouched.
- Reading the Common JWT goes through the bot session's existing accessor, so expiry is
  handled by `AuthSessionImpl` (re-auth or `/idm/tokens`, depending on
  `commonJwt.enabled`).
- The prefix is normalized because `pubkey/authenticate` returns it prefixed and
  `/idm/tokens` does not.
- There is no app session step. Retry and error messages reuse
  `AuthenticationRetry` with the same "user has not installed the app" wording.

`AuthSessionOboImpl` is generalized to accept any authenticator exposing
`retrieveOboSessionTokenByUserId/Username` (a small internal interface or abstract base),
so the new authenticator returns the same session type and `refresh()` re-runs the bearer
call.

Alternatives considered:
- *Keep the existing authenticators and sign the app JWT with the bot key.* Rejected: it
  still performs the app handshake that App 2.0 removes.
- *Send the bot session token in the `sessionToken` header.* Works today with zero new
  plumbing, but the user wants the Common JWT, which is the documented App 2.0 credential;
  the session token stays only as the placeholder argument stripped by `OAuthentication`.

### 3. Factory and wiring
- `AuthenticatorFactory.getOboAuthenticator(AuthSession botSession)` (new overload): when
  `config.getApp().isAppV2()`, returns `OboAuthenticatorCommonJwtImpl`; otherwise
  delegates to the existing `getOboAuthenticator()`. The no-arg method throws a clear
  `AuthInitializationException` when App 2.0 is configured, since there is no bot session.
- `SymphonyBdk` constructor: validate App 2.0 requires a bot (throw
  `AuthInitializationException`), authenticate the bot first, then build the OBO
  authenticator with the bot session. The extension app authenticator is built only when
  the app section has RSA or certificate credentials (`app.isRsaAuthenticationConfigured()
  || app.isCertificateAuthenticationConfigured()`), which is equivalent to today for
  `"1.0"`.
- Spring `BdkOboServiceConfig`: the `oboAuthenticator` bean takes
  `Optional<AuthSession> botSession` and uses the new overload for App 2.0 (failing with
  `BeanInitializationException` when absent). The `extensionAppAuthenticator` bean is not
  created when App 2.0 has no app credentials, so the app starter's Circle of Trust beans
  fail with a clear missing-bean error only if the user actually enables them.

### 4. `isConfigured()` semantics
`BdkExtAppConfig.isConfigured()` returns `isNotEmpty(appId)` when `isAppV2()`, else the
current check. `BdkConfig.isOboConfigured()` is unchanged.

## Risks / Trade-offs

- **[Risk]** Certificate-authenticated bots were not probed (tibot uses RSA). If the
  certificate login does not return a Common JWT, App 2.0 OBO fails.
  → Mitigation: the "Common JWT not available" error is explicit; add a manual check on a
  cert bot before release.
- **[Risk]** Every bot Common JWT refresh with `commonJwt.enabled: false` re-authenticates
  the bot (login event every ~5 min of OBO activity).
  → Mitigation: document that App 2.0 users should enable `commonJwt.enabled` for the
  cheaper `/idm/tokens` refresh, once the OBO guard is lifted in a later change. Until then
  this is the current bot behavior and acceptable.
- **[Risk]** App 2.0 users who need Circle of Trust still need an app key.
  → Mitigation: documented as a known limitation; keep `app.privateKey` support for
  `"2.0"`.
- **[Trade-off]** `OAuthentication` stripping `sessionToken` is implicit. Cover it with a
  test asserting the exact headers sent.

## Migration Plan

None for existing users: `app.type` is optional and defaults to `"1.0"`. App 2.0 users add
`type: "2.0"` and may remove `app.privateKey`/`app.certificate` unless they use Circle of
Trust.

## Open Questions

- What is the App 2.0 contract for Circle of Trust (endpoint, headers)? Needed for a
  follow-up change.

## Revision: the app owns its service account

The first version linked the App 2.0 to the configured `bot` and used the bot session's
Common JWT. It was revised so that the config only talks about the app:

```yaml
app:
  type: "2.0"
  appId: app-id
  privateKey:
    path: /path/to/app/rsa-private-key.pem
```

- The app credentials authenticate the app service account through the regular service
  account login (`BotAuthenticatorRsaImpl` / `BotAuthenticatorCertImpl`), with
  `app.appId` as username, overridable with the optional `app.username`.
- `OboAuthenticatorCommonJwtImpl` owns that session: it authenticates it lazily on the
  first OBO call, never retrieves a KM token for it (`AuthSessionImpl` opt-out), and
  refreshes its Common JWT through `/idm/tokens` (falling back to a new login).
- `AuthenticatorFactory.getOboAuthenticator()` returns it for App 2.0; the
  `getOboAuthenticator(AuthSession)` overload, the bot-first wiring in `SymphonyBdk` and
  the Spring `OnExtensionAppCredentialsCondition` are removed.
- App 2.0 together with a `bot:` section is rejected with an
  `AuthInitializationException`.
- `isConfigured()` requires app credentials for both types, so Circle of Trust keeps
  working with the app key as for `"1.0"`.
- App 2.0 does not back the bot services: without a `bot:` section the BDK runs in its
  existing OBO-only mode.
