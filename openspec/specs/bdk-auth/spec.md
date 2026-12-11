# Bdk-Auth Specification

## Purpose

Defines how the BDK authenticates against Symphony: bot (service account) sessions,
app sessions (OBO, extension app / Circle of Trust), and the tokens they carry
(session token, Key Manager token, Common JWT).

## Requirements

### Requirement: SKD support determination without a configured Agent
When refreshing session tokens, the BDK SHALL determine whether Key Manager (KM) token retrieval can be skipped using only the pod-issued JWT's `skd` claim if no Agent is explicitly configured (i.e. `BdkConfig.getAgent()` does not override the parent pod configuration). The BDK SHALL NOT attempt to query Agent version information in this case.

#### Scenario: No Agent configured and pod enables SKD
- **WHEN** the BDK config does not explicitly configure an Agent (host/scheme/port/context all default to the pod)
- **AND** the pod-issued session JWT's `skd` claim is `true`
- **THEN** the BDK SHALL skip Key Manager token retrieval
- **AND** the BDK SHALL NOT call the Agent's version endpoint

#### Scenario: No Agent configured and pod disables SKD
- **WHEN** the BDK config does not explicitly configure an Agent
- **AND** the pod-issued session JWT's `skd` claim is `false` or absent
- **THEN** the BDK SHALL retrieve a Key Manager token as before

### Requirement: SKD support determination with a configured Agent
When an Agent is explicitly configured (`BdkConfig.getAgent()` overrides the parent pod configuration), the BDK SHALL continue to determine SKD support by combining the pod's `skd` JWT claim with the configured Agent's reported version, exactly as before this change.

#### Scenario: Configured Agent is new enough
- **WHEN** the BDK config explicitly configures an Agent
- **AND** the pod-issued session JWT's `skd` claim is `true`
- **AND** the configured Agent reports a version higher than 24.12
- **THEN** the BDK SHALL skip Key Manager token retrieval

#### Scenario: Configured Agent is too old or unreachable
- **WHEN** the BDK config explicitly configures an Agent
- **AND** the configured Agent's version cannot be retrieved, or is 24.12 or lower
- **THEN** the BDK SHALL retrieve a Key Manager token, regardless of the pod's `skd` claim

### Requirement: App 2.0 configuration via app.type
The BDK configuration model SHALL support a `type` field on the `app:` section with
allowed values `"1.0"` (default) and `"2.0"`. When `app.type` is `"2.0"`, the app is
backed by its own service account, authenticated with the app credentials
(`app.privateKey` or `app.certificate`). The app section SHALL be considered configured
when `app.appId` and app credentials are set, as for `"1.0"`. An optional `app.username`
field SHALL override the app service account username, which defaults to `app.appId`.

#### Scenario: App 2.0 configured without a bot
- **WHEN** the BDK config declares `app.type: "2.0"`, `app.appId` and `app.privateKey`
  (or `app.certificate`), and no `bot:` section
- **THEN** OBO is considered configured
- **AND** bot services are not available, as for any config without a bot

#### Scenario: App service account username
- **WHEN** the BDK config declares `app.type: "2.0"` without `app.username`
- **THEN** the app service account SHALL authenticate with `app.appId` as username
- **AND WHEN** `app.username` is set, it SHALL be used instead

#### Scenario: Default type preserves current behavior
- **WHEN** the BDK config omits `app.type`, or sets it to `"1.0"`
- **THEN** the app section is considered configured only if `app.appId` and a valid
  `app.privateKey` or `app.certificate` are both set, exactly as before this change

#### Scenario: Unrecognized type value
- **WHEN** `app.type` is set to a value other than `"1.0"` or `"2.0"`
- **THEN** the BDK SHALL log a warning and behave as `"1.0"`

#### Scenario: App 2.0 without a bot section
- **WHEN** the BDK config declares a configured App 2.0 and no `bot` username
- **THEN** the BDK SHALL authenticate the app service account as the bot, so the bot services work

#### Scenario: App 2.0 declared together with a bot
- **WHEN** the BDK config declares a configured App 2.0 and a `bot:` section
- **THEN** the BDK SHALL keep the explicit `bot` credentials for the bot services
  and use the app service account for OBO

### Requirement: OBO authentication with the app service account Common JWT for App 2.0
When `app.type` is `"2.0"`, the BDK SHALL authenticate the app service account with the
app credentials on first OBO use (RSA `/login/pubkey/authenticate` or certificate
`/sessionauth/v1/authenticate`, without Key Manager authentication), then authenticate
OBO sessions by calling `/login/pubkey/app/user/{userId}/authenticate` or
`/login/pubkey/app/username/{username}/authenticate` with an
`Authorization: Bearer <jwt>` header carrying the app service account's current Common
JWT, and SHALL NOT call `/login/pubkey/app/authenticate`.

#### Scenario: OBO by user ID
- **WHEN** the BDK is configured with an App 2.0
- **AND** `obo(userId)` is invoked
- **THEN** the BDK SHALL call `pubkey/app/user/{userId}/authenticate` with the app
  service account's Common JWT as bearer token
- **AND** return an OBO session whose session token is the one returned by that call
- **AND** no request is sent to `pubkey/app/authenticate`

#### Scenario: OBO by username
- **WHEN** the BDK is configured with an App 2.0
- **AND** `obo(username)` is invoked
- **THEN** the BDK SHALL call `pubkey/app/username/{username}/authenticate` with the
  app service account's Common JWT as bearer token

#### Scenario: App service account authenticated once
- **WHEN** several OBO authentications are performed
- **THEN** the app service account SHALL be authenticated only on the first one, and
  its session reused afterwards

#### Scenario: Expired Common JWT
- **WHEN** the app service account's Common JWT is expired or about to expire at the
  time of an OBO authentication or OBO session refresh
- **THEN** the BDK SHALL refresh it with `/login/idm/tokens`, falling back to a new
  app service account authentication if that fails, before calling the OBO endpoint

#### Scenario: Bearer prefix is normalized
- **WHEN** the Common JWT is held with or without a leading `Bearer ` prefix
- **THEN** the `Authorization` header sent on the OBO call SHALL be exactly
  `Bearer <jwt>`, with a single prefix

#### Scenario: Common JWT not available
- **WHEN** the app service account session has no Common JWT (pod older than SBE 20.14)
- **THEN** OBO authentication SHALL fail with an error explaining that App 2.0 requires
  the Common JWT feature on the pod

### Requirement: Extension app authentication unchanged for App 2.0
When `app.type` is `"2.0"`, extension app (Circle of Trust) authentication SHALL keep
using `app.appId` and the app private key or certificate, exactly as for
`app.type: "1.0"`.

#### Scenario: App 2.0 Circle of Trust
- **WHEN** the BDK config declares a configured App 2.0
- **THEN** `appAuthenticator()` SHALL authenticate extension apps exactly as for
  `app.type: "1.0"`
