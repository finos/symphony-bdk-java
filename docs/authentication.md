---
layout: default
title: Authentication
nav_order: 5
---

# Authentication
The Symphony BDK authentication API allows developers to authenticate their bots and apps using either RSA or
certificate authentication modes.

The following sections will explain you:
- how to authenticate your bot service account
- how to authentication your extension application
- how to use OBO (On Behalf Of) authentication

## Bot authentication
In this section we will see how to authenticate a bot service account. You will notice that everything has to be done
through your BDK `config.yaml`, making your code completely agnostic to authentication modes (RSA or certificate).

Only one of certificate or RSA authentication should be configured in one BDK `config.yaml`. If both of them are
provided, an `AuthInitializationException` will be thrown when you try to authenticate to the bot service account.

### Bot authentication using RSA
> Read more about RSA authentication [here](https://docs.developers.symphony.com/building-bots-on-symphony/authentication/rsa-authentication)

Required `config.yaml` setup:
```yaml
host: acme.symphony.com
bot:
    username: bot-username
    privateKey:
      path: /path/to/rsa/private-key.pem
```

### Bot authentication using Client Certificate
> Read more about Client Certificate authentication [here](https://docs.developers.symphony.com/building-bots-on-symphony/authentication/certificate-authentication)

Required `config.yaml` setup:
```yaml
host: acme.symphony.com
bot:
    username: bot-username
    certificate:
      path: /path/to/certificate.p12
      password: YourCertificatePassword
```

### Bot authentication deep-dive
The code snippet below explains how to manually retrieve your bot authentication session. However, note that by default
those operations are done behind the scene through the `SymphonyBdk` entry point.
```java
@Slf4j
public class Example {

    public static void main(String[] args) throws Exception {
        // create bdk entry point
        final SymphonyBdk bdk = new SymphonyBdk(loadFromClasspath("/config.yaml"));
        // at this point your bot is already authenticated
        // here's how to retrieve the authentication session
        final AuthSession botSession = bdk.botSession();
        log.info("sessionToken: {}", botSession.getSessionToken());
        log.info("keyManagerToken: {}", botSession.getKeyManagerToken());
        // if session has expired (e.g. an API endpoint returns 401), you can manually trigger a re-auth
        botSession.refresh();
    }
}
```

### Authentication using private key and certificate content
Instead of configuring the path of RSA private key or certificate in config file, you can also authenticate the bot and
extension app by using directly the private key or certificate content. This feature is useful when either RSA private key
or certificate are fetched from an external secrets storage. The code snippet below will give you an example showing
how to set directly the private key content to the Bdk configuration for authenticating the bot.
```java
@Slf4j
public class Example {

    public static void main(String[] args) throws Exception {
        // Loading the configuration
        BdkConfig config = loadFromClasspath("/config.yaml");
        byte[] privateKeyContent = FileUtils.readFileToByteArray(new File("path/to/privatekey.pem"));
        config.getBot().getPrivateKey().setContent(privateKeyContent);
        // create bdk entry point
        final SymphonyBdk bdk = new SymphonyBdk(config);
        // at this point your bot is already authenticated
        // here's how to retrieve the authentication session
        final AuthSession botSession = bdk.botSession();
        log.info("sessionToken: {}", botSession.getSessionToken());
        log.info("keyManagerToken: {}", botSession.getKeyManagerToken());
        // if session has expired (e.g. an API endpoint returns 401), you can manually trigger a re-auth
        botSession.refresh();
    }
}
```

At the same time, only one of path and the content of private key or certificate are allowed to be configured. If both of
them are configured, an `AuthInitializationException` will be thrown.

### Multiple service accounts
By design, the `SymphonyBdk` object contains a single bot session. However, you might want to create an application that
has to handle multiple bot sessions, potentially using different authentication modes. This is possible by creating
multiple instances of `SymphonyBdk` using different configurations:
```java
public class Example {

    public static void main(String[] args) throws Exception {

        final SymphonyBdk bot1 = new SymphonyBdk(loadFromClasspath("/config-bot1.yaml"));
        final SymphonyBdk bot2 = new SymphonyBdk(loadFromClasspath("/config-bot2.yaml"));

        // bot2 creates an IM with bot1
        bot2.streams().create(bot1.botInfo().getId());
    }
}
```

## App authentication
Application authentication is completely optional but remains required if you want to implement the Circle Of trust
or if you want to use OBO.

Only one of certificate or RSA authentication should be configured in one BDK `config.yaml`. If both of them are
provided, an `AuthInitializationException` will be thrown when you try to authenticate to the extension application.

### App authentication using RSA

Required `config.yaml` setup:
```yaml
host: acme.symphony.com
app:
    appId: app-id
    privateKey:
      path: /path/to/rsa/private-key.pem
```

### App Authentication using Client Certificate

Required `config.yaml` setup:
```yaml
host: acme.symphony.com
app:
    appId: app-id
    certificate:
      path: /path/to/certificate.p12
      password: YourCertificatePassword
```

### Circle Of Trust
> Read more about Circle Of Trust [here](https://docs.developers.symphony.com/building-extension-applications-on-symphony/app-authentication/circle-of-trust-authentication)

```java
public class Example {

  public static void main(String[] args) throws BdkConfigException, AuthInitializationException, AuthUnauthorizedException {

    // setup SymphonyBdk facade object
    final SymphonyBdk bdk = new SymphonyBdk(loadFromSymphonyDir("config.yaml"));

    final AppAuthSession appAuth = bdk.appAuthenticator().authenticateExtensionApp("appToken");

    final String ta = appAuth.getAppToken();
    final String ts = appAuth.getSymphonyToken();

    bdk.appAuthenticator().validateTokens(ta, ts);
  }
}
```

### OBO (On Behalf Of) authentication
> Read more about OBO authentication [here](https://docs.developers.symphony.com/building-extension-applications-on-symphony/app-authentication/obo-authentication)

The following example shows how to retrieve OBO sessions using `username` (type `String`) or `userId` (type `Long`)
and to call services which have OBO endpoints (users, streams and messages so far):
```java
public class Example {

  public static void main(String[] args) throws BdkConfigException, AuthInitializationException, AuthUnauthorizedException {

    // setup SymphonyBdk facade object
    final SymphonyBdk bdk = new SymphonyBdk(loadFromSymphonyDir("config.yaml"));

    final AuthSession oboSessionUsername = bdk.obo("user.name");
    final AuthSession oboSessionUserId = bdk.obo(123456789L);

    // list streams OBO user "user.name"
    bdk.obo(oboSessionUsername).streams().listStreams(new StreamFilter());

    // or send a message OBO:
    Message message = Message.builder().content("<messageML>Hello, World</messageML>").build();
    bdk.obo(oboSessionUserId).messages().send("streamID", message);
  }
}
```

### App 2.0

An App 2.0 is an app backed by its own service account. The app credentials authenticate that service account, and
the pod accepts its Common JWT as the app credential for OBO authentication. Declare it with `type: "2.0"` in the `app`
section, without any `bot` section:

```yaml
host: acme.symphony.com

app:
  type: "2.0"
  appId: app-id
  privateKey:
    path: /path/to/app/rsa-private-key.pem
```

With this configuration:
- The app service account authenticates with `appId` as username. Set `app.username` to override it if the service
  account username differs from the `appId`. `app.certificate` can be used instead of `app.privateKey`.
- The app service account is authenticated on the first OBO authentication, and its session is reused afterwards. No
  Key Manager token is retrieved for it.
- OBO sessions (`bdk.obo(username)`, `bdk.obo(userId)`) are retrieved by calling
  `/login/pubkey/app/user/{userId}/authenticate` or `/login/pubkey/app/username/{username}/authenticate` with the app
  service account's Common JWT as `Authorization: Bearer` header. The app session token step
  (`/login/pubkey/app/authenticate`) is skipped. The OBO API is the same as described in the
  [OBO section](#obo-on-behalf-of-authentication).
- The Common JWT is refreshed with `/login/idm/tokens` when it is about to expire, before each OBO authentication or OBO
  session refresh. If that fails, the app service account authenticates again.
- The app service account does not back the bot services: as for any configuration without a `bot`, they throw a
  `BotNotConfiguredException` (see [BDK running without Bot username](#bdk-running-without-bot-username-service-account-configured)).
- An App 2.0 cannot be configured together with a `bot`: an `AuthInitializationException` is thrown at startup (wrapped
  in a `BeanInitializationException` with the Spring Boot starter).
- The Common JWT is required on the pod (SBE 20.14 or later). If the app service account session has none, OBO
  authentication fails with an `UnsupportedOperationException`. App 2.0 OBO has only been verified with RSA
  authentication; check that your pod returns a Common JWT if you use certificate authentication.

The [Circle Of Trust](#circle-of-trust) (extension app authentication) keeps using the `appId` and the app private key or
certificate, exactly as for an app with type `"1.0"`.

The default `type` is `"1.0"`: the app authenticates with the app endpoints (`/login/pubkey/app/authenticate`), as
described above.

### BDK running without Bot username (service account) configured

When the bot `username` (service account) is not configured in the Bdk configuration, the bot project will be still runnable but only in the
OBO mode if the app authentication is well-configured.

The `config.yaml` requires at least the application configuration:

```yaml
host: acme.symphony.com
app:
    appId: app-id
    privateKey:
      path: /path/to/private-key.pem
```

If users still try to access to Bdk services directly from `SymphonyBdk` facade object,
a `NoBotConfigException` will be thrown.

The following example shows how a bot project works without bot `username` configured:

```java
public class Example {

  public static void main(String[] args) throws BdkConfigException, AuthInitializationException, AuthUnauthorizedException {

    // setup SymphonyBdk facade object
    // a warning will be logged to warn that the bot project will be runnable only in OBO mode
    final SymphonyBdk bdk = new SymphonyBdk(loadFromSymphonyDir("no_bot_config.yaml"));

    final AuthSession oboSessionUsername = bdk.obo("user.name");

    // if user call bdk.streams().listStreams(new StreamFilter()), a NoBotConfigException will be thrown
    // list streams OBO user "user.name"
    bdk.obo(oboSessionUsername).streams().listStreams(new StreamFilter());

  }
}
```

----
[Home :house:](./index.html)
