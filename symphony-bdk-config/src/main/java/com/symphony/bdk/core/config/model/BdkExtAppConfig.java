package com.symphony.bdk.core.config.model;

import static org.apache.commons.lang3.ObjectUtils.isNotEmpty;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apiguardian.api.API;

@Slf4j
@Getter
@Setter
@API(status = API.Status.STABLE)
public class BdkExtAppConfig extends BdkAuthenticationConfig {

  /**
   * Default app type: the app authenticates with the app endpoints ({@code pubkey/app/authenticate}).
   */
  public static final String APP_TYPE_V1 = "1.0";

  /**
   * App 2.0: the app is backed by its own service account. The app credentials authenticate that service account,
   * whose Common JWT is used for OBO authentication.
   */
  public static final String APP_TYPE_V2 = "2.0";

  private String appId;

  /**
   * Type of the app, either {@value #APP_TYPE_V1} (default) or {@value #APP_TYPE_V2}.
   * Any other value is treated as {@value #APP_TYPE_V1}.
   */
  private String type = APP_TYPE_V1;

  /**
   * App 2.0 only: username of the app service account. Optional, defaults to {@code appId}.
   */
  @API(status = API.Status.EXPERIMENTAL)
  private String username;

  public void setType(String type) {
    if (!APP_TYPE_V1.equals(type) && !APP_TYPE_V2.equals(type)) {
      log.warn("Unrecognized app type '{}', allowed values are \"{}\" and \"{}\". Falling back to \"{}\".",
          type, APP_TYPE_V1, APP_TYPE_V2, APP_TYPE_V1);
      this.type = APP_TYPE_V1;
      return;
    }
    this.type = type;
  }

  /**
   * Check if the app is an App 2.0, i.e. backed by its own service account.
   *
   * @return true if {@code type} is {@value #APP_TYPE_V2}
   */
  public boolean isAppV2() {
    return APP_TYPE_V2.equals(this.type);
  }

  /**
   * App 2.0 only: the username of the app service account, i.e. {@code username} if set, {@code appId} otherwise.
   *
   * @return the app service account username
   */
  @API(status = API.Status.EXPERIMENTAL)
  public String getServiceAccountUsername() {
    return isNotBlank(this.username) ? this.username : this.appId;
  }

  /**
   * Check if the Extension App is configured or not.
   *
   * @return true if the Extension App is configured
   */
  public boolean isConfigured() {
    return isNotEmpty(appId) && (isRsaAuthenticationConfigured() || isCertificateAuthenticationConfigured());
  }

}
