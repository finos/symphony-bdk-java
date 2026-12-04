# Tasks

## 1. Config model

- [x] 1.1 Add a `type` field (`String`, default `"1.0"`) to `BdkExtAppConfig`
  (symphony-bdk-config) with an `isAppV2()` helper (`"2.0".equals(type)`), logging a
  warning when `type` is set to anything other than `"1.0"`/`"2.0"`; verify with unit
  tests covering default, `"1.0"`, `"2.0"` and an unrecognized value.
- [x] 1.2 Make `BdkExtAppConfig.isConfigured()` return `isNotEmpty(appId)` when
  `isAppV2()`; verify with unit tests: App 2.0 with only `appId` → configured; App 2.0
  without `appId` → not configured; existing `"1.0"` tests unchanged.

## 2. OBO authenticator backed by the bot Common JWT

- [x] 2.1 Extract the OBO session-token contract used by `AuthSessionOboImpl`
  (`retrieveOboSessionTokenByUserId/Username`) so it no longer requires
  `OboAuthenticatorRsaImpl`; verify existing `AuthSessionOboImplTest` and
  `OboAuthenticatorRsaImplTest` pass unchanged.
- [x] 2.2 Add `OboAuthenticatorCommonJwtImpl` (`auth.impl`): takes retry config, `appId`,
  a dedicated login `ApiClient` and the bot `AuthSessionImpl`; registers an enforced
  `OAuthentication` whose supplier returns `"Bearer " + <bot Common JWT without prefix>`;
  calls `pubkeyAppUserUserIdAuthenticatePost` / `pubkeyAppUsernameUsernameAuthenticatePost`
  with the bot session token as the stripped `sessionToken` argument; never calls
  `pubkeyAppAuthenticatePost`. Verify with a MockServer/mocked-`ApiClient` unit test
  asserting: the request has `Authorization: Bearer <jwt>` and no `sessionToken` header;
  the OBO session token is the response `token`; no call to `pubkey/app/authenticate`.
- [x] 2.3 Cover prefix and expiry: tests where the bot JWT is prefixed and unprefixed
  (header always has one `Bearer `), where the bot JWT is near expiry (bot session refresh
  is triggered before the OBO call), and where the bot session has no Common JWT (clear
  error mentioning App 2.0 and SBE 20.14). Also assert `refresh()` on the returned OBO
  session re-runs the bearer call.
- [x] 2.4 Keep retry/unauthorized handling: on 401 the error message says the user has not
  installed app `appId`; verify with a test.

## 3. Factory and core wiring

- [x] 3.1 Add `AuthenticatorFactory.getOboAuthenticator(AuthSession botSession)`: returns
  `OboAuthenticatorCommonJwtImpl` when `config.getApp().isAppV2()`, else delegates to
  `getOboAuthenticator()`; the no-arg method throws `AuthInitializationException` for App
  2.0. Reject a bot session that is not an `AuthSessionImpl` with an explicit error. Verify
  with `AuthenticatorFactoryTest` cases for both types.
- [x] 3.2 In `SymphonyBdk`'s constructor: throw `AuthInitializationException` when App 2.0
  is declared without a configured bot; authenticate the bot before building the OBO
  authenticator and pass the bot session; build the extension app authenticator only when
  the app section has RSA or certificate credentials. Verify with `SymphonyBdkTest`:
  App 2.0 without bot → exception; App 2.0 with bot and no app key → `obo(…)` works and
  `appAuthenticator()` throws a clear error; App 2.0 with app key → `appAuthenticator()`
  works; `"1.0"` configs unchanged.

## 4. Spring Boot starter

- [x] 4.1 In `BdkOboServiceConfig`, make the `oboAuthenticator` bean take
  `Optional<AuthSession> botSession` and use the new factory overload for App 2.0
  (`BeanInitializationException` when the bot session is absent); verify with a Spring
  context test using `bdk.app.type=2.0` and no app key.
- [x] 4.2 Skip the `extensionAppAuthenticator` bean when App 2.0 has no app credentials;
  verify with a context test that the context starts and the bean is absent, and that it
  is present when an app key is configured.

## 5. Documentation

- [x] 5.1 Add an "App 2.0" section to `docs/authentication.md`: the concept, `app.type:
  "2.0"`, OBO through the bot Common JWT, that Circle of Trust still needs app
  credentials, and the cert-bot caveat; proofread against the implemented behavior.
- [x] 5.2 Document `type` (default and allowed values) in the `app:` section of
  `docs/configuration.md`; verify the YAML snippet matches a config used in the tests.

## 6. Manual verification

- [x] 6.1 Run an OBO example against ai-s6 with `app: { appId: tibot, type: "2.0" }` and no
  app key: `bdk.obo(<real user>)` returns a session and `/pod/v2/sessioninfo` shows the
  target user.

## Workflow follow-up

- Archive this change after the implementation is reviewed and merged.
- Separate change: Circle of Trust for App 2.0 once its contract is known; optionally lift
  the `commonJwt.enabled` + OBO guard.
