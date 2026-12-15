package com.symphony.bdk.spring.config;

import static com.symphony.bdk.core.auth.impl.OAuthentication.BEARER_AUTH;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.auth.AuthenticatorFactory;
import com.symphony.bdk.core.auth.ExtensionAppTokensRepository;
import com.symphony.bdk.core.auth.exception.AuthInitializationException;
import com.symphony.bdk.core.auth.exception.AuthUnauthorizedException;
import com.symphony.bdk.core.auth.impl.AuthenticatorFactoryImpl;
import com.symphony.bdk.core.auth.impl.InMemoryTokensRepository;
import com.symphony.bdk.core.auth.impl.OAuthSession;
import com.symphony.bdk.core.auth.impl.OAuthentication;
import com.symphony.bdk.core.client.ApiClientFactory;
import com.symphony.bdk.core.config.model.BdkConfig;
import com.symphony.bdk.http.api.ApiClient;
import com.symphony.bdk.http.api.ApiClientBuilderProvider;
import com.symphony.bdk.http.jdk.ApiClientBuilderProviderJdk;
import com.symphony.bdk.spring.SymphonyBdkCoreProperties;
import com.symphony.bdk.template.api.TemplateEngine;
import com.symphony.bdk.template.freemarker.FreeMarkerEngine;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;

import java.util.Optional;

/**
 * Configuration and injection of the main BDK/Core classes as beans within the Spring application context.
 */
@Slf4j
public class BdkCoreConfig {

  @Bean
  @ConditionalOnMissingBean
  public ApiClientBuilderProvider apiClientBuilderProvider() {
    return new ApiClientBuilderProviderJdk();
  }

  @Bean
  @ConditionalOnMissingBean
  public ApiClientFactory apiClientFactory(SymphonyBdkCoreProperties properties,
      ApiClientBuilderProvider apiClientBuilderProvider) {
    return new ApiClientFactory(properties, apiClientBuilderProvider);
  }

  public ApiClientFactory apiClientFactory(SymphonyBdkCoreProperties properties) {
    return apiClientFactory(properties, apiClientBuilderProvider());
  }

  @Bean(name = "agentApiClient")
  public ApiClient agentApiClient(ApiClientFactory apiClientFactory, Optional<AuthSession> botSession,
      BdkConfig config) {
    ApiClient client = apiClientFactory.getAgentClient();
    addCommonJwtConfig(client, botSession, config);
    return client;
  }

  @Bean(name = "streamApiClient")
  public ApiClient streamApiClient(ApiClientFactory apiClientFactory, Optional<AuthSession> botSession,
      BdkConfig config) {
    ApiClient client = apiClientFactory.getStreamClient();
    addCommonJwtConfig(client, botSession, config);
    return client;
  }

  @Bean(name = "datafeedAgentApiClient")
  public ApiClient datafeedAgentApiClient(ApiClientFactory apiClientFactory, Optional<AuthSession> botSession,
      BdkConfig config) {
    ApiClient client = apiClientFactory.getDatafeedAgentClient();
    addCommonJwtConfig(client, botSession, config);
    return client;
  }

  @Bean(name = "datahoseAgentApiClient")
  public ApiClient datahoseAgentApiClient(ApiClientFactory apiClientFactory, Optional<AuthSession> botSession,
      BdkConfig config) {
    ApiClient client = apiClientFactory.getDatahoseAgentClient();
    addCommonJwtConfig(client, botSession, config);
    return client;
  }

  @Bean(name = "podApiClient")
  public ApiClient podApiClient(ApiClientFactory apiClientFactory, Optional<AuthSession> botSession, BdkConfig config) {
    ApiClient client = apiClientFactory.getPodClient();
    addCommonJwtConfig(client, botSession, config);
    return client;
  }

  @Bean(name = "usersApiClient")
  public ApiClient usersApiClient(ApiClientFactory apiClientFactory, Optional<AuthSession> botSession, BdkConfig config) {
    ApiClient client = apiClientFactory.getUsersClient();
    addCommonJwtConfig(client, botSession, config);
    return client;
  }

  @Bean(name = "relayApiClient")
  public ApiClient relayApiClient(ApiClientFactory apiClientFactory) {
    return apiClientFactory.getRelayClient();
  }

  @Bean(name = "loginApiClient")
  public ApiClient loginApiClient(ApiClientFactory apiClientFactory) {
    return apiClientFactory.getLoginClient();
  }

  @Bean(name = "keyAuthApiClient")
  @ConditionalOnExpression("'${bdk.bot.certificatePath:}' != '' or ('${bdk.app.type:}' == '2.0' and '${bdk.app.certificatePath:}' != '')")
  public ApiClient keyAuthApiClient(ApiClientFactory apiClientFactory) {
    return apiClientFactory.getKeyAuthClient();
  }

  @Bean(name = "sessionAuthApiClient")
  @ConditionalOnExpression("'${bdk.bot.certificatePath:}' != '' or ('${bdk.app.type:}' == '2.0' and '${bdk.app.certificatePath:}' != '')")
  public ApiClient sessionAuthApiClient(ApiClientFactory apiClientFactory) {
    return apiClientFactory.getSessionAuthClient();
  }

  @Bean
  @ConditionalOnMissingBean
  public ExtensionAppTokensRepository extensionAppTokensRepository() {
    return new InMemoryTokensRepository();
  }

  @Bean
  @ConditionalOnMissingBean
  public AuthenticatorFactory authenticatorFactory(SymphonyBdkCoreProperties properties,
      ApiClientFactory apiClientFactory, ExtensionAppTokensRepository extensionAppTokensRepository) {
    return new AuthenticatorFactoryImpl(properties, apiClientFactory, extensionAppTokensRepository);
  }

  @Bean
  @ConditionalOnMissingBean
  public TemplateEngine templateEngine() {
    return new FreeMarkerEngine();
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnExpression("'${bdk.bot.username:}' != '' or ('${bdk.app.type:}' == '2.0' and '${bdk.app.appId:}' != '')")
  public AuthSession botSession(AuthenticatorFactory authenticatorFactory) {
    try {
      return authenticatorFactory.getBotAuthenticator().authenticateBot();
    } catch (AuthUnauthorizedException | AuthInitializationException e) {
      throw new BeanInitializationException("Unable to authenticate bot", e);
    }
  }

  private void addCommonJwtConfig(ApiClient client, Optional<AuthSession> botSession, BdkConfig config) {
    if (config.isCommonJwtEnabled()) {
      if (config.isOboConfigured()) {
        throw new UnsupportedOperationException(
            "Common JWT feature is not available yet in OBO mode, please set commonJwt.enabled to false.");
      } else if (botSession.isPresent()) {
        final OAuthSession oAuthSession = new OAuthSession(botSession.get());
        client.getAuthentications().put(BEARER_AUTH, new OAuthentication(oAuthSession::getBearerToken));
        client.addEnforcedAuthenticationScheme(BEARER_AUTH);
      }
    }
  }
}
