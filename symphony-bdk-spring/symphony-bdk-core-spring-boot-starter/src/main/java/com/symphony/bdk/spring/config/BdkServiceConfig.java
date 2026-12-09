package com.symphony.bdk.spring.config;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.config.model.BdkConfig;
import com.symphony.bdk.core.retry.RetryWithRecoveryBuilder;
import com.symphony.bdk.core.service.application.ApplicationService;
import com.symphony.bdk.core.service.connection.ConnectionService;
import com.symphony.bdk.core.service.datafeed.DatafeedLoop;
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
import com.symphony.bdk.gen.api.AppEntitlementApi;
import com.symphony.bdk.gen.api.ApplicationApi;
import com.symphony.bdk.gen.api.AttachmentsApi;
import com.symphony.bdk.gen.api.AuditTrailApi;
import com.symphony.bdk.gen.api.ConnectionApi;
import com.symphony.bdk.gen.api.DefaultApi;
import com.symphony.bdk.gen.api.DisclaimerApi;
import com.symphony.bdk.gen.api.MessageApi;
import com.symphony.bdk.gen.api.MessageSuppressionApi;
import com.symphony.bdk.gen.api.MessagesApi;
import com.symphony.bdk.gen.api.PodApi;
import com.symphony.bdk.gen.api.PresenceApi;
import com.symphony.bdk.gen.api.RoomMembershipApi;
import com.symphony.bdk.gen.api.SbeUsersApi;
import com.symphony.bdk.gen.api.SessionApi;
import com.symphony.bdk.gen.api.ShareApi;
import com.symphony.bdk.gen.api.SignalsApi;
import com.symphony.bdk.gen.api.StreamSearchApi;
import com.symphony.bdk.gen.api.StreamsApi;
import com.symphony.bdk.gen.api.SystemApi;
import com.symphony.bdk.gen.api.UserApi;
import com.symphony.bdk.gen.api.UsersApi;
import com.symphony.bdk.http.api.ApiClient;
import com.symphony.bdk.spring.service.BotInfoService;
import com.symphony.bdk.template.api.TemplateEngine;

import org.apiguardian.api.API;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Injection of Core services within the Spring application context.
 */
@API(status = API.Status.EXPERIMENTAL)
@ConditionalOnBean(name = "botSession")
public class BdkServiceConfig {

  @Bean
  @ConditionalOnMissingBean
  public SessionService sessionService(SessionApi sessionApi, AuthSession botSession, BdkConfig config) {
    return new SessionService(sessionApi, botSession, new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public StreamService streamService(StreamsApi streamsApi, RoomMembershipApi roomMembershipApi, ShareApi shareApi, MessagesApi messagesApi,
      StreamSearchApi streamSearchApi, AuthSession botSession, BdkConfig config) {
    return new StreamService(streamsApi, roomMembershipApi, shareApi, messagesApi, streamSearchApi, botSession, new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public UserService userService(UserApi userApi, UsersApi usersApi, AuditTrailApi auditTrailApi, SbeUsersApi sbeUsersApi, AuthSession botSession, BdkConfig config) {
    return new UserService(userApi, usersApi, auditTrailApi, sbeUsersApi, botSession, new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public CompanyService companyService(
      @Qualifier("usersApiClient") ApiClient usersApiClient, AuthSession botSession, BdkConfig config) {
    return new CompanyService(usersApiClient, botSession, new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public ClientDataService clientDataService(
      @Qualifier("usersApiClient") ApiClient usersApiClient, AuthSession botSession, BdkConfig config) {
    return new ClientDataService(usersApiClient, botSession, new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public DisclaimerService disclaimerService(DisclaimerApi disclaimerApi, AuthSession botSession, BdkConfig config) {
    return new DisclaimerService(disclaimerApi, botSession, new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public PresenceService presenceService(PresenceApi presenceApi, AuthSession botSession, BdkConfig config) {
    return new PresenceService(presenceApi, botSession,
        new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public ConnectionService connectionService(ConnectionApi connectionApi, AuthSession botSession, BdkConfig config) {
    return new ConnectionService(connectionApi, botSession,
        new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public SignalService signalService(SignalsApi signalsApi, AuthSession botSession, BdkConfig config) {
    return new SignalService(signalsApi, botSession, new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public ApplicationService applicationService(ApplicationApi applicationApi,
      AppEntitlementApi appEntitlementApi, AuthSession botSession, BdkConfig config) {
    return new ApplicationService(applicationApi, appEntitlementApi, botSession,
        new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnProperty(value = "bdk.datafeed.enabled", havingValue = "true", matchIfMissing = true)
  @ConditionalOnMissingBean
  public HealthService healthService(SystemApi systemApi, SignalsApi signalsApi, AuthSession botSession,
      DatafeedLoop datafeedLoop) {
    return new HealthService(systemApi, signalsApi, botSession, datafeedLoop);
  }

  @Bean
  @ConditionalOnMissingBean
  public MessageService messageService(
      final MessagesApi messagesApi,
      final MessageApi messageApi,
      final MessageSuppressionApi messageSuppressionApi,
      final StreamsApi streamsApi,
      final PodApi podApi,
      final AttachmentsApi attachmentsApi,
      final DefaultApi defaultApi,
      final AuthSession botSession,
      final TemplateEngine templateEngine,
      final BdkConfig config
  ) {
    return new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi, podApi, attachmentsApi,
        defaultApi, botSession, templateEngine, new RetryWithRecoveryBuilder<>().retryConfig(config.getRetry()));
  }

  @Bean
  @ConditionalOnMissingBean
  public BotInfoService botInfoService(SessionService sessionService) {
    return new BotInfoService(sessionService);
  }
}
