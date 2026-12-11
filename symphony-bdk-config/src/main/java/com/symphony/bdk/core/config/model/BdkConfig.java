package com.symphony.bdk.core.config.model;

import static org.apache.commons.lang3.StringUtils.isNotEmpty;

import lombok.Getter;
import lombok.Setter;
import org.apiguardian.api.API;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Class holding the whole BDK configuration
 */
@Getter
@Setter
@API(status = API.Status.STABLE)
public class BdkConfig extends BdkServerConfig {

  private BdkAgentConfig agent = new BdkAgentConfig(this);
  private BdkClientConfig pod = new BdkClientConfig(this);
  private BdkClientConfig keyManager = new BdkClientConfig(this);
  private BdkClientConfig sessionAuth = new BdkClientConfig(this);

  private BdkBotConfig bot = new BdkBotConfig();
  private BdkExtAppConfig app = new BdkExtAppConfig();
  private BdkSslConfig ssl = new BdkSslConfig();

  private BdkRetryConfig retry = new BdkRetryConfig();
  private BdkDatafeedConfig datafeed = new BdkDatafeedConfig();
  private BdkDatahoseConfig datahose = new BdkDatahoseConfig();
  private BdkCommonJwtConfig commonJwt = new BdkCommonJwtConfig();
  private Map<String, Object> extensions = new LinkedHashMap<>();

  /**
   * Check if OBO is configured. Checks {@link BdkExtAppConfig#isConfigured()} on field {@link #app}.
   *
   * @return true if OBO is configured.
   */
  public boolean isOboConfigured() {
    return app.isConfigured();
  }

  public boolean isBotConfigured() {
    return bot != null && isNotEmpty(bot.getUsername());
  }

  /**
   * App 2.0 only: when the app is an App 2.0 and no bot username is configured, the app service account is also the
   * bot, i.e. the bot is configured with the app service account username and credentials. It does nothing for any
   * other configuration, and it never overrides an explicitly configured bot.
   */
  @API(status = API.Status.EXPERIMENTAL)
  public void applyAppV2ServiceAccountAsBot() {
    if (isBotConfigured() || app == null || !app.isAppV2() || !app.isConfigured()) {
      return;
    }
    final BdkBotConfig serviceAccount = new BdkBotConfig();
    serviceAccount.setUsername(app.getServiceAccountUsername());
    serviceAccount.setPrivateKey(app.getPrivateKey());
    serviceAccount.setCertificate(app.getCertificate());
    serviceAccount.setPrivateKeyPath(app.getPrivateKeyPath());
    serviceAccount.setPrivateKeyContent(app.getPrivateKeyContent());
    serviceAccount.setCertificatePath(app.getCertificatePath());
    serviceAccount.setCertificateContent(app.getCertificateContent());
    serviceAccount.setCertificatePassword(app.getCertificatePassword());
    this.bot = serviceAccount;
  }

  /**
   * Check if Common JWT feature is enabled. Checks {@link BdkCommonJwtConfig#enabled} ()} on field {@link #commonJwt}.
   *
   * @return true if Common JWT is enabled.
   */
  public boolean isCommonJwtEnabled() {
    return this.getCommonJwt().getEnabled();
  }

  /**
   * Returns the retry configuration used for DataFeed services.
   *
   * @return {@link BdkDatafeedConfig#retry} from {@link #datafeed} if not null, {@link #retry} otherwise
   */
  public BdkRetryConfig getDatafeedRetryConfig() {
    return datafeed.getRetry() == null ? retry : datafeed.getRetry();
  }

  public void setAgent(BdkAgentConfig agent) {
    this.agent = attachParent(agent);
  }

  public void setPod(BdkClientConfig pod) {
    this.pod = attachParent(pod);
  }

  public void setKeyManager(BdkClientConfig keyManager) {
    this.keyManager = attachParent(keyManager);
  }

  public void setSessionAuth(BdkClientConfig sessionAuth) {
    this.sessionAuth = attachParent(sessionAuth);
  }

  private <T extends BdkClientConfig> T attachParent(T config) {
    config.setParentConfig(this);
    return config;
  }
}
