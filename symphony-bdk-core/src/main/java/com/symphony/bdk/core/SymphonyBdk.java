package com.symphony.bdk.core;

import com.symphony.bdk.core.activity.ActivityRegistry;
import com.symphony.bdk.core.auth.*;
import com.symphony.bdk.core.auth.exception.AuthInitializationException;
import com.symphony.bdk.core.auth.exception.AuthUnauthorizedException;
import com.symphony.bdk.core.auth.impl.AuthenticatorFactoryImpl;
import com.symphony.bdk.core.client.ApiClientFactory;
import com.symphony.bdk.core.config.exception.BotNotConfiguredException;
import com.symphony.bdk.core.config.model.BdkConfig;
import com.symphony.bdk.core.extension.DatafeedEventSource;
import com.symphony.bdk.core.extension.ExtensionService;
import com.symphony.bdk.core.extension.MessageRetrieverOverride;
import com.symphony.bdk.core.extension.MessageSenderOverride;
import com.symphony.bdk.core.retry.RetryWithRecoveryBuilder;
import com.symphony.bdk.core.service.application.ApplicationService;
import com.symphony.bdk.core.service.connection.ConnectionService;
import com.symphony.bdk.core.service.datafeed.DatafeedLoop;
import com.symphony.bdk.core.service.datafeed.DatahoseLoop;
import com.symphony.bdk.core.service.disclaimer.DisclaimerService;
import com.symphony.bdk.core.service.health.HealthService;
import com.symphony.bdk.core.service.message.MessageService;
import com.symphony.bdk.core.service.presence.PresenceService;
import com.symphony.bdk.core.service.session.SessionService;
import com.symphony.bdk.core.service.signal.SignalService;
import com.symphony.bdk.core.service.stream.StreamService;
import com.symphony.bdk.core.service.clientdata.ClientDataService;
import com.symphony.bdk.core.service.company.CompanyService;
import com.symphony.bdk.core.service.user.UserService;
import com.symphony.bdk.core.util.ServiceLookup;
import com.symphony.bdk.extension.BdkExtension;
import com.symphony.bdk.gen.api.model.UserV2;
import com.symphony.bdk.http.api.ApiClientBuilderProvider;
import com.symphony.bdk.http.api.HttpClient;

import lombok.extern.slf4j.Slf4j;
import org.apiguardian.api.API;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

/**
 * BDK entry point.
 */
@Slf4j
@API(status = API.Status.STABLE)
public class SymphonyBdk {

  private final BdkConfig config;

  private final OboAuthenticator oboAuthenticator;
  private final ExtensionAppAuthenticator extensionAppAuthenticator;

  private final AuthSession botSession;
  private final ExtAppAuthSession extAppAuthSession;
  private final UserV2 botInfo;
  private final DatafeedLoop datafeedLoop;
  private final DatahoseLoop datahoseLoop;
  private final ActivityRegistry activityRegistry;
  private final StreamService streamService;
  private final UserService userService;
  private final CompanyService companyService;
  private final ClientDataService clientDataService;
  private final MessageService messageService;
  private final PresenceService presenceService;
  private final ConnectionService connectionService;
  private final SignalService signalService;
  private final ApplicationService applicationService;
  private final DisclaimerService disclaimerService;
  private final SessionService sessionService;
  private final HealthService healthService;
  private final ExtensionService extensionService;

  private final ExtAppServices extAppServices;

  private final MessageSenderOverride messageSenderOverride;
  private final MessageRetrieverOverride messageRetrieverOverride;

  /**
   * Returns a new {@link SymphonyBdkBuilder} for fluent initialization.
   *
   * @return new instance of {@link SymphonyBdkBuilder}.
   */
  @API(status = API.Status.EXPERIMENTAL)
  public static SymphonyBdkBuilder builder() {
    return new SymphonyBdkBuilder();
  }

  /**
   * Default public constructor.
   *
   * <p>For more advanced initialization, consider using {@link SymphonyBdk#builder()} that
   * provides advanced options through the {@link SymphonyBdkBuilder}.
   *
   * @param config Configuration properties, usually loaded from {@link com.symphony.bdk.core.config.BdkConfigLoader}.
   * @throws AuthInitializationException when unable to read/parse a RSA Private Key or a certificate
   * @throws AuthUnauthorizedException authentication issue (e.g. 401)
   */
  public SymphonyBdk(BdkConfig config) throws AuthInitializationException, AuthUnauthorizedException {
    this(config, null, null, Collections.emptyList());
  }

  protected SymphonyBdk(
      BdkConfig config,
      @Nullable ApiClientFactory apiClientFactory,
      @Nullable AuthenticatorFactory authenticatorFactory
  ) throws AuthInitializationException, AuthUnauthorizedException {
    this(config, apiClientFactory, authenticatorFactory, Collections.emptyList());
  }

  protected SymphonyBdk(
      BdkConfig config,
      @Nullable ApiClientFactory apiClientFactory,
      @Nullable AuthenticatorFactory authenticatorFactory,
      List<Class<? extends BdkExtension>> preRegisteredExtensions
  ) throws AuthInitializationException, AuthUnauthorizedException {

    this.config = config;
    // an App 2.0 service account is also the bot: no need to configure the bot explicitly
    this.config.applyAppV2ServiceAccountAsBot();

    if (apiClientFactory == null) {
      apiClientFactory = new ApiClientFactory(this.config);
    }

    if (authenticatorFactory == null) {
      authenticatorFactory = new AuthenticatorFactoryImpl(this.config, apiClientFactory);
    }

    this.oboAuthenticator = config.isOboConfigured() ? authenticatorFactory.getOboAuthenticator() : null;
    this.extensionAppAuthenticator =
        config.isOboConfigured() ? authenticatorFactory.getExtensionAppAuthenticator() : null;

    // Step 1: authenticate bot (needed for Aware injection in extensions)
    if (config.isBotConfigured()) {
      this.botSession = authenticatorFactory.getBotAuthenticator().authenticateBot();
    } else {
      log.info(
          "Bot (service account) credentials have not been configured. You can however use services in OBO mode if app authentication is configured.");
      this.botSession = null;
    }

    // Step 2: create ExtensionService and register pre-registered extensions before ServiceFactory
    this.extensionService = new ExtensionService(
        apiClientFactory,
        this.botSession,
        new RetryWithRecoveryBuilder<>().retryConfig(this.config.getRetry()),
        this.config
    );
    preRegisteredExtensions.forEach(this.extensionService::register);

    // Step 3: extract capabilities from extensions before constructing services
    this.messageSenderOverride = this.extensionService.findMessageSenderOverride().orElse(null);
    this.messageRetrieverOverride = this.extensionService.findMessageRetrieverOverride().orElse(null);
    final DatafeedEventSource datafeedEventSource =
        this.extensionService.findDatafeedEventSource().orElse(null);
    this.extensionService.markCapabilitiesExtracted();

    // Step 4: construct ServiceFactory with extracted capabilities
    ServiceFactory serviceFactory = null;
    if (config.isBotConfigured()) {
      serviceFactory = new ServiceFactory(apiClientFactory, this.botSession, config,
          this.messageSenderOverride, this.messageRetrieverOverride, datafeedEventSource);
    }

    this.sessionService = serviceFactory != null ? serviceFactory.getSessionService() : null;
    this.userService = serviceFactory != null ? serviceFactory.getUserService() : null;
    this.companyService = serviceFactory != null ? serviceFactory.getCompanyService() : null;
    this.clientDataService = serviceFactory != null ? serviceFactory.getClientDataService() : null;
    this.streamService = serviceFactory != null ? serviceFactory.getStreamService() : null;
    this.presenceService = serviceFactory != null ? serviceFactory.getPresenceService() : null;
    this.connectionService = serviceFactory != null ? serviceFactory.getConnectionService() : null;
    this.signalService = serviceFactory != null ? serviceFactory.getSignalService() : null;
    this.applicationService = serviceFactory != null ? serviceFactory.getApplicationService() : null;
    this.messageService = serviceFactory != null ? serviceFactory.getMessageService() : null;
    this.disclaimerService = serviceFactory != null ? serviceFactory.getDisclaimerService() : null;

    if (config.isOboConfigured()) {
      ExtAppAuthenticator extAppAuthenticator = authenticatorFactory.getExtAppAuthenticator();
      this.extAppAuthSession = extAppAuthenticator.authenticateExtApp();
      this.extAppServices = new ExtAppServices(apiClientFactory, this.extAppAuthSession, this.config);
    } else {
      this.extAppServices = null;
      this.extAppAuthSession = null;
    }

    // retrieve bot session info
    this.botInfo = sessionService != null ? sessionService.getSession() : null;

    this.datafeedLoop = serviceFactory != null ? serviceFactory.getDatafeedLoop(this.botInfo) : null;
    this.datahoseLoop = serviceFactory != null ? serviceFactory.getDatahoseLoop(this.botInfo) : null;
    this.healthService = serviceFactory != null ? serviceFactory.getHealthService() : null;
    if (healthService != null) {
      this.healthService.setDatafeedLoop(this.datafeedLoop);
    }

    // setup activities
    this.activityRegistry = this.datafeedLoop != null ? new ActivityRegistry(this.botInfo, this.datafeedLoop) : null;

    // Step 5: notify extensions that BDK is fully started
    this.extensionService.onBdkStarted(this);

    // Step 6: wire shutdown hook for extension lifecycle
    Runtime.getRuntime().addShutdownHook(new Thread(this.extensionService::onBdkStopped,
        "bdk-extension-shutdown"));
  }

  /**
   * Get the {@link HttpClient.Builder} from a Bdk entry point.
   * The returned HttpClient builder instance depends on which {@link ApiClientBuilderProvider} is implemented.
   *
   * @return {@link HttpClient.Builder} HttpClient builder instance.
   */
  public HttpClient.Builder http() {
    return HttpClient.builder(ServiceLookup.lookupSingleService(ApiClientBuilderProvider.class));
  }

  /**
   * Get the {@link MessageService} from a Bdk entry point.
   * The returned message service instance.
   *
   * @return {@link MessageService} message service instance.
   */
  public MessageService messages() {
    return getOrThrowNoBotConfig(this.messageService);
  }

  /**
   * Get the {@link DatafeedLoop} from a Bdk entry point.
   * The returned datafeed service instance depends on the configuration of datafeed version.
   *
   * @return {@link DatafeedLoop} datafeed service instance.
   */
  public DatafeedLoop datafeed() {
    return getOrThrowNoBotConfig(this.datafeedLoop);
  }

  public DatahoseLoop datahose() {
    return getOrThrowNoBotConfig(this.datahoseLoop);
  }

  /**
   * Get the {@link UserService} from a Bdk entry point.
   *
   * @return {@link UserService} user service instance.
   */
  public UserService users() {
    return getOrThrowNoBotConfig(this.userService);
  }

  /**
   * Get the {@link CompanyService} from a Bdk entry point.
   *
   * @return {@link CompanyService} instance.
   */
  public CompanyService companies() {
    return getOrThrowNoBotConfig(this.companyService);
  }

  /**
   * Get the {@link ClientDataService} from a Bdk entry point.
   *
   * @return {@link ClientDataService} instance.
   */
  public ClientDataService clientData() {
    return getOrThrowNoBotConfig(this.clientDataService);
  }

  /**
   * Get the {@link ClientDataService} from a Bdk entry point.
   *
   * @return {@link ClientDataService} instance.
   */
  public ClientDataService getClientDataService() {
    return this.clientDataService;
  }

  /**
   * Get the {@link StreamService} from a Bdk entry point.
   *
   * @return {@link StreamService} user service instance.
   */
  public StreamService streams() {
    return getOrThrowNoBotConfig(this.streamService);
  }

  /**
   * Get the {@link DisclaimerService} from a Bdk entry point.
   *
   * @return {@link DisclaimerService} disclaimer service instance.
   */
  public DisclaimerService disclaimers() {
    return getOrThrowNoBotConfig(this.disclaimerService);
  }

  /**
   * Get the {@link PresenceService} from a Bdk entry point.
   *
   * @return {@link PresenceService} presence service instance.
   */
  public PresenceService presences() {
    return getOrThrowNoBotConfig(this.presenceService);
  }

  /**
   * Get the {@link ConnectionService} from a Bdk entry point.
   *
   * @return {@link ConnectionService} connection service instance.
   */
  public ConnectionService connections() {
    return getOrThrowNoBotConfig(this.connectionService);
  }

  /**
   * Get the {@link SignalService} from a Bdk entry point.
   *
   * @return {@link SignalService} signal service instance.
   */
  public SignalService signals() {
    return getOrThrowNoBotConfig(this.signalService);
  }

  /**
   * Get the {@link ApplicationService} from a Bdk entry point.
   *
   * @return {@link ApplicationService} application service instance.
   */
  public ApplicationService applications() {
    return getOrThrowNoBotConfig(this.applicationService);
  }

  /**
   * Get the {@link HealthService} from a Bdk entry point.
   *
   * @return {@link HealthService} health service instance.
   */
  public HealthService health() {
    return getOrThrowNoBotConfig(this.healthService);
  }

  /**
   * Get the {@link SessionService} from a Bdk entry point.
   *
   * @return {@link SessionService} session service instance.
   */
  public SessionService sessions() {
    return getOrThrowNoBotConfig(this.sessionService);
  }

  /**
   * Returns the {@link ActivityRegistry} in order to register Command or Form activities.
   *
   * @return the single {@link ActivityRegistry}
   */
  public ActivityRegistry activities() {
    return getOrThrowNoBotConfig(this.activityRegistry);
  }

  /**
   * OBO Authenticate by using user Id.
   *
   * @param id User id
   * @return Obo authentication session
   */
  public AuthSession obo(Long id) throws AuthUnauthorizedException {
    return this.getOboAuthenticator().authenticateByUserId(id);
  }

  /**
   * OBO Authenticate by using username.
   *
   * @param username Username
   * @return Obo authentication session
   */
  public AuthSession obo(String username) throws AuthUnauthorizedException {
    return this.getOboAuthenticator().authenticateByUsername(username);
  }

  /**
   * Get an {@link OboServices} gathering all OBO enabled services
   *
   * @param oboSession the OBO session to use
   * @return an {@link OboServices} instance using the provided OBO session
   */
  public OboServices obo(AuthSession oboSession) {
    return new OboServices(config, oboSession, this.messageSenderOverride, this.messageRetrieverOverride);
  }

  /**
   * Get an {@link ExtAppServices} gathering all extension app enabled services
   * @return an {@link ExtAppServices} instance
   */
  public ExtAppServices app() {
    return this.extAppServices;
  }

  /**
   * Returns the {@link ExtensionAppAuthenticator}.
   *
   * @return the {@link ExtensionAppAuthenticator}
   */
  public ExtensionAppAuthenticator appAuthenticator() {
    return this.getExtensionAppAuthenticator();
  }

  /**
   * Returns the extension app auth session.
   *
   * @return extension app auth session.
   */
  @API(status = API.Status.EXPERIMENTAL)
  public ExtAppAuthSession extAppAuthSession() {
    return Optional.ofNullable(this.extAppAuthSession)
        .orElseThrow(() -> new IllegalStateException("Cannot get App auth session. Ext app is not configured."));
  }

  /**
   * Returns the Bot session.
   *
   * @return the bot {@link AuthSession}
   */
  @API(status = API.Status.EXPERIMENTAL)
  public AuthSession botSession() {
    return this.botSession;
  }

  /**
   * Returns the bot information.
   *
   * @return bot information.
   */
  @API(status = API.Status.EXPERIMENTAL)
  public UserV2 botInfo() {
    return this.botInfo;
  }

  /**
   * Returns the current configuration object.
   *
   * @return current configuration.
   */
  public BdkConfig config() {
    return this.config;
  }

  @API(status = API.Status.EXPERIMENTAL)
  public ExtensionService extensions() {
    return this.extensionService;
  }

  private <T> T getOrThrowNoBotConfig(T field) {
    return Optional.ofNullable(field).orElseThrow(BotNotConfiguredException::new);
  }

  protected ExtensionAppAuthenticator getExtensionAppAuthenticator() {
    return Optional.ofNullable(this.extensionAppAuthenticator)
        .orElseThrow(() -> new IllegalStateException("Extension app is not configured."));
  }

  protected OboAuthenticator getOboAuthenticator() {
    return Optional.ofNullable(this.oboAuthenticator)
        .orElseThrow(() -> new IllegalStateException("OBO is not configured."));
  }
}
