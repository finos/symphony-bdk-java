package com.symphony.bdk.core;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.client.ApiClientFactory;
import com.symphony.bdk.core.config.model.BdkConfig;
import com.symphony.bdk.core.extension.MessageRetrieverOverride;
import com.symphony.bdk.core.extension.MessageSenderOverride;
import com.symphony.bdk.core.service.connection.OboConnectionService;
import com.symphony.bdk.core.service.message.OboMessageService;
import com.symphony.bdk.core.service.presence.OboPresenceService;
import com.symphony.bdk.core.service.session.OboSessionService;
import com.symphony.bdk.core.service.signal.OboSignalService;
import com.symphony.bdk.core.service.stream.OboStreamService;
import com.symphony.bdk.core.service.clientdata.OboClientDataService;
import com.symphony.bdk.core.service.company.OboCompanyService;
import com.symphony.bdk.core.service.user.OboUserService;

import org.apiguardian.api.API;

import org.jspecify.annotations.Nullable;

/**
 * Entry point for OBO-enabled services.
 */
@API(status = API.Status.EXPERIMENTAL)
public class OboServices {

  private final OboStreamService oboStreamService;
  private final OboUserService oboUserService;
  private final OboCompanyService oboCompanyService;
  private final OboClientDataService oboClientDataService;
  private final OboMessageService oboMessageService;
  private final OboPresenceService oboPresenceService;
  private final OboConnectionService oboConnectionService;
  private final OboSignalService oboSignalService;
  private final OboSessionService oboSessionService;

  public OboServices(BdkConfig config, AuthSession oboSession) {
    this(config, oboSession, null, null);
  }

  public OboServices(
      BdkConfig config,
      AuthSession oboSession,
      @Nullable MessageSenderOverride messageSenderOverride,
      @Nullable MessageRetrieverOverride messageRetrieverOverride
  ) {
    final ServiceFactory serviceFactory = new ServiceFactory(new ApiClientFactory(config), oboSession, config,
        messageSenderOverride, messageRetrieverOverride, null);

    oboStreamService = serviceFactory.getStreamService();
    oboUserService = serviceFactory.getUserService();
    oboCompanyService = serviceFactory.getCompanyService();
    oboClientDataService = serviceFactory.getClientDataService();
    oboMessageService = serviceFactory.getMessageService();
    oboPresenceService = serviceFactory.getPresenceService();
    oboConnectionService = serviceFactory.getConnectionService();
    oboSignalService = serviceFactory.getSignalService();
    oboSessionService = serviceFactory.getSessionService();
  }

  /**
   * Get the {@link OboStreamService} using the provided OBO session in constructor.
   *
   * @return an {@link OboStreamService} instance with the provided OBO session.
   */
  public OboStreamService streams() {
    return oboStreamService;
  }

  /**
   * Get the {@link OboUserService} using the provided OBO session in constructor.
   *
   * @return an {@link OboUserService} instance with the provided OBO session.
   */
  public OboUserService users() {
    return oboUserService;
  }

  /**
   * Get the {@link OboCompanyService} using the provided OBO session in constructor.
   *
   * @return an {@link OboCompanyService} instance with the provided OBO session.
   */
  public OboCompanyService companies() {
    return oboCompanyService;
  }

  /**
   * Get the {@link OboCompanyService} using the provided OBO session in constructor.
   *
   * @return an {@link OboCompanyService} instance with the provided OBO session.
   */
  public OboCompanyService getCompanyService() {
    return oboCompanyService;
  }

  /**
   * Get the {@link OboClientDataService} using the provided OBO session in constructor.
   *
   * @return an {@link OboClientDataService} instance with the provided OBO session.
   */
  public OboClientDataService clientData() {
    return oboClientDataService;
  }

  /**
   * Get the {@link OboClientDataService} using the provided OBO session in constructor.
   *
   * @return an {@link OboClientDataService} instance with the provided OBO session.
   */
  public OboClientDataService getClientDataService() {
    return oboClientDataService;
  }

  /**
   * Get the {@link OboPresenceService} using the provided OBO session in constructor.
   *
   * @return an {@link OboPresenceService} instance with the provided OBO session.
   */
  public OboPresenceService presences() {
    return oboPresenceService;
  }

  /**
   * Get the {@link OboConnectionService} using the provided OBO session in constructor.
   *
   * @return an {@link OboConnectionService} instance with the provided OBO session.
   */
  public OboConnectionService connections() {
    return oboConnectionService;
  }

  /**
   * Get the {@link OboSignalService} using the provided OBO session in constructor.
   * The returned signal service instance.
   *
   * @return an {@link OboSignalService} instance with the provided OBO session.
   */
  public OboSignalService signals() {
    return oboSignalService;
  }

  /**
   * Get the {@link OboMessageService} using the provided OBO session in constructor.
   * The returned message service instance.
   *
   * @return an {@link OboMessageService} instance with the provided OBO session.
   */
  public OboMessageService messages() {
    return oboMessageService;
  }

  /**
   * Get the {@link OboSessionService} using the provided OBO session in constructor.
   * The returned session service instance.
   *
   * @return an {@link OboSessionService} instance with the provided OBO session.
   */
  public OboSessionService sessions() {
    return oboSessionService;
  }
}
