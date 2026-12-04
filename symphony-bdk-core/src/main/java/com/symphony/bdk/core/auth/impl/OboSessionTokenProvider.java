package com.symphony.bdk.core.auth.impl;

import com.symphony.bdk.core.auth.OboAuthenticator;
import com.symphony.bdk.core.auth.exception.AuthUnauthorizedException;

import org.apiguardian.api.API;

/**
 * {@link OboAuthenticator} able to retrieve OBO session tokens, used by {@link AuthSessionOboImpl} to authenticate
 * and refresh OBO sessions.
 */
@API(status = API.Status.INTERNAL)
public interface OboSessionTokenProvider extends OboAuthenticator {

  /**
   * Retrieves an OBO session token for a user.
   *
   * @param userId Id of the user.
   * @return the OBO session token.
   */
  String retrieveOboSessionTokenByUserId(Long userId) throws AuthUnauthorizedException;

  /**
   * Retrieves an OBO session token for a user.
   *
   * @param username Username of the user.
   * @return the OBO session token.
   */
  String retrieveOboSessionTokenByUsername(String username) throws AuthUnauthorizedException;
}
