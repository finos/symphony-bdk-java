# Proposal

## Why

Symphony now supports "App 2.0": an app whose identity is linked to a service account
(bot). For such apps, the bot's Common JWT (the `authorizationToken` returned by bot
authentication, renewable through `/login/idm/tokens`) is accepted by the pod as the app
credential. BDK users currently have to configure and maintain a second RSA/certificate
key pair under `app:` and BDK performs a separate app handshake
(`/login/pubkey/app/authenticate`) before every OBO authentication, even though the pod
no longer needs it.

This was verified on ai-s6 with the App 2.0 bot `tibot`: `POST
/login/pubkey/app/user/{uid}/authenticate` and `/login/pubkey/app/username/{username}/authenticate`
called with `Authorization: Bearer <bot Common JWT>` (both the token returned by
`pubkey/authenticate` and one refreshed via `/idm/tokens`) return 200 and an OBO session
that acts as the target user, with no app session token at all.

## What Changes

- Add a `type` field to the `app:` config section (`BdkExtAppConfig`): `"1.0"` (default,
  current behavior) or `"2.0"` (app backed by its own service account), and an optional
  `app.username` field (App 2.0 service account username, defaults to `appId`).
- When `app.type` is `"2.0"`:
  - The app credentials (`app.privateKey` or `app.certificate`) authenticate the app
    service account; no `bot:` section is needed.
  - OBO authentication uses the app service account's Common JWT as a bearer token on
    the `pubkey/app/user/{uid}` and `pubkey/app/username/{username}` endpoints, and never
    calls `pubkey/app/authenticate`.
  - Configuring a `bot:` section as well is rejected at startup.
- Circle of Trust / extension app authentication is unchanged: it keeps using `appId` and
  the app private key or certificate.
- Update `docs/authentication.md` and `docs/configuration.md`.
- No behavior change for configs that omit `app.type` or set it to `"1.0"`.

## Capabilities

### New Capabilities

(none)

### Modified Capabilities

- `bdk-auth`: adds requirements for declaring an App 2.0 app via `app.type: "2.0"`, for
  OBO authentication with the bot's Common JWT, and for keeping extension app
  authentication on the existing app-credential path.

## Impact

- `symphony-bdk-config`: `BdkExtAppConfig` (new `type` field, `isConfigured()`).
- `symphony-bdk-core`:
  - new OBO authenticator implementation backed by the bot `AuthSession`;
  - `AuthenticatorFactory` (OBO authenticator built from the bot session for App 2.0);
  - `SymphonyBdk` constructor (bot authentication must happen before the OBO
    authenticator is built; extension app authenticator only built when app credentials
    exist).
- `symphony-bdk-core-spring-boot-starter`: `BdkOboServiceConfig` (OBO and extension app
  authenticator beans).
- No breaking changes: the new field is optional and defaults to `"1.0"`.
- Docs: `docs/authentication.md`, `docs/configuration.md`.
