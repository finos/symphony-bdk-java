package com.symphony.bdk.core.service.user;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.retry.RetryWithRecovery;
import com.symphony.bdk.core.retry.RetryWithRecoveryBuilder;
import com.symphony.bdk.core.retry.function.SupplierWithApiException;
import com.symphony.bdk.core.service.OboService;
import com.symphony.bdk.core.service.pagination.CursorBasedPaginatedApi;
import com.symphony.bdk.core.service.pagination.CursorBasedPaginatedService;
import com.symphony.bdk.core.service.pagination.OffsetBasedPaginatedApi;
import com.symphony.bdk.core.service.pagination.OffsetBasedPaginatedService;
import com.symphony.bdk.core.service.pagination.PaginatedService;
import com.symphony.bdk.core.service.pagination.model.CursorPaginatedPayload;
import com.symphony.bdk.core.service.pagination.model.CursorPaginationAttribute;
import com.symphony.bdk.core.service.pagination.model.PaginationAttribute;
import com.symphony.bdk.core.service.pagination.model.StreamPaginationAttribute;
import com.symphony.bdk.core.service.user.constant.RoleId;
import com.symphony.bdk.core.service.user.mapper.UserDetailMapper;
import com.symphony.bdk.core.service.user.mapper.UserLookupMapper;
import com.symphony.bdk.core.service.user.model.UserListFilter;
import com.symphony.bdk.gen.api.AuditTrailApi;
import com.symphony.bdk.gen.api.SbeUsersApi;
import com.symphony.bdk.gen.api.UserApi;
import com.symphony.bdk.gen.api.UsersApi;
import com.symphony.bdk.gen.api.model.Avatar;
import com.symphony.bdk.gen.api.model.AvatarUpdate;
import com.symphony.bdk.gen.api.model.DelegateAction;
import com.symphony.bdk.gen.api.model.Disclaimer;
import com.symphony.bdk.gen.api.model.Feature;
import com.symphony.bdk.gen.api.model.FollowersList;
import com.symphony.bdk.gen.api.model.FollowersListResponse;
import com.symphony.bdk.gen.api.model.FollowingListResponse;
import com.symphony.bdk.gen.api.model.RoleDetail;
import com.symphony.bdk.gen.api.model.StringId;
import com.symphony.bdk.gen.api.model.V5UserArrayResponse;
import com.symphony.bdk.gen.api.model.UserDetail;
import com.symphony.bdk.gen.api.model.UserFilter;
import com.symphony.bdk.gen.api.model.V5UserLookupList;
import com.symphony.bdk.gen.api.model.V5UserResponse;
import com.symphony.bdk.gen.api.model.UserSearchQuery;
import com.symphony.bdk.gen.api.model.UserSearchResults;
import com.symphony.bdk.gen.api.model.UserStatus;
import com.symphony.bdk.gen.api.model.UserSuspension;
import com.symphony.bdk.gen.api.model.UserV2;
import com.symphony.bdk.gen.api.model.V1AuditTrailInitiatorList;
import com.symphony.bdk.gen.api.model.V1AuditTrailInitiatorResponse;
import com.symphony.bdk.gen.api.model.V2UserAttributes;
import com.symphony.bdk.gen.api.model.V2UserCreate;
import com.symphony.bdk.gen.api.model.V2UserDetail;
import com.symphony.bdk.gen.api.model.V2UserList;
import com.symphony.bdk.http.api.ApiException;
import com.symphony.bdk.http.api.ApiRuntimeException;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.IOUtils;
import org.apiguardian.api.API;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * Service class for managing users.
 * <p>
 * This service is used for retrieving information about a particular user,
 * search users by ids, emails or usernames, perform some action related to
 * user like:
 * <p><ul>
 * <li>Add or remove roles from an user</li>
 * <li>Get or update avatar of an user</li>
 * <li>Get, assign or unassign disclaimer to an user</li>
 * <li>Get, update feature entitlements of an user</li>
 * <li>Get, update status of an user</li>
 * </ul></p>
 */
@Slf4j
@API(status = API.Status.STABLE)
public class UserService implements OboUserService, OboService<OboUserService> {

  /**
   * Maximum number of uids, emails or usernames accepted by a single /v5/users lookup call.
   */
  private static final int LOOKUP_BATCH_SIZE = 100;

  /**
   * Maximum number of users returned by a single /v5/users/list call.
   */
  private static final int LIST_USERS_MAX_LIMIT = 100;

  private final UserApi userApi;
  private final UsersApi usersApi;
  private final @Nullable SbeUsersApi sbeUsersApi;
  private final AuditTrailApi auditTrailApi;
  private final AuthSession authSession;
  private final RetryWithRecoveryBuilder<?> retryBuilder;

  /**
   * Creates a {@link UserService} without a {@link SbeUsersApi}: the methods calling the /v5/users endpoints
   * ({@link #listUsersByIds(List, Boolean)}, {@link #listUsersByEmails(List, Boolean)}, {@link #listUsers} and
   * {@link #listAllUsers}) throw an {@link IllegalStateException}. Use
   * {@link #UserService(UserApi, UsersApi, AuditTrailApi, SbeUsersApi, AuthSession, RetryWithRecoveryBuilder)} to
   * enable them.
   */
  public UserService(UserApi userApi, UsersApi usersApi, AuditTrailApi auditTrailApi, AuthSession authSession,
      RetryWithRecoveryBuilder<?> retryBuilder) {
    this(userApi, usersApi, auditTrailApi, (SbeUsersApi) null, authSession, retryBuilder);
  }

  public UserService(UserApi userApi, UsersApi usersApi, AuditTrailApi auditTrailApi,
      @Nullable SbeUsersApi sbeUsersApi, AuthSession authSession,
      RetryWithRecoveryBuilder<?> retryBuilder) {
    this.userApi = userApi;
    this.usersApi = usersApi;
    this.sbeUsersApi = sbeUsersApi;
    this.auditTrailApi = auditTrailApi;
    this.authSession = authSession;
    this.retryBuilder = RetryWithRecoveryBuilder.copyWithoutRecoveryStrategies(retryBuilder)
        .recoveryStrategy(ApiException::isUnauthorized, authSession::refresh);
  }

  /**
   * Creates a {@link UserService} without a {@link SbeUsersApi}: the methods calling the /v5/users endpoints
   * ({@link #listUsersByIds(List, Boolean)}, {@link #listUsersByEmails(List, Boolean)}, {@link #listUsers} and
   * {@link #listAllUsers}) throw an {@link IllegalStateException}. Use
   * {@link #UserService(UserApi, UsersApi, AuditTrailApi, SbeUsersApi, RetryWithRecoveryBuilder)} to enable them.
   */
  public UserService(UserApi userApi, UsersApi usersApi, AuditTrailApi auditTrailApi,
      RetryWithRecoveryBuilder<?> retryBuilder) {
    this(userApi, usersApi, auditTrailApi, (SbeUsersApi) null, retryBuilder);
  }

  public UserService(UserApi userApi, UsersApi usersApi, AuditTrailApi auditTrailApi,
      @Nullable SbeUsersApi sbeUsersApi, RetryWithRecoveryBuilder<?> retryBuilder) {
    this.userApi = userApi;
    this.usersApi = usersApi;
    this.sbeUsersApi = sbeUsersApi;
    this.auditTrailApi = auditTrailApi;
    this.authSession = null;
    this.retryBuilder = RetryWithRecoveryBuilder.copyWithoutRecoveryStrategies(retryBuilder);
  }

  @Override
  public OboUserService obo(AuthSession oboSession) {
    return new UserService(userApi, usersApi, auditTrailApi, sbeUsersApi, oboSession, retryBuilder);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<UserV2> listUsersByIds(List<Long> uidList, @Nullable Boolean active) {
    SbeUsersApi api = requireSbeUsersApi();
    // the server reports uids lower than 1 as invalid, they cannot match any user
    List<String> uids = uidList.stream()
        .filter(uid -> uid != null && uid > 0)
        .distinct()
        .map(String::valueOf)
        .collect(Collectors.toList());
    return this.lookupUsersInBatches("searchUserByIds", uids,
        batch -> () -> api.lookupUsers(authSession.getSessionToken(), batch, null, null, active));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public List<UserV2> listUsersByIds(List<Long> uidList, @Nullable Boolean local, @Nullable Boolean active) {
    String uids = uidList.stream().map(String::valueOf).collect(Collectors.joining(","));
    V2UserList v2UserList = executeAndRetry("searchUserByIds",
        () -> usersApi.v3UsersGet(uids, null, null, local, active, authSession.getSessionToken()));
    return this.getUsersOrEmpty(v2UserList);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<UserV2> listUsersByIds(List<Long> uidList) {
    String uids = uidList.stream().map(String::valueOf).collect(Collectors.joining(","));
    V2UserList v2UserList = executeAndRetry("searchUserByIds",
        () -> usersApi.v3UsersGet(uids, null, null, false, null, authSession.getSessionToken()));
    return this.getUsersOrEmpty(v2UserList);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<UserV2> listUsersByEmails(List<String> emailList, @Nullable Boolean active) {
    SbeUsersApi api = requireSbeUsersApi();
    return this.lookupUsersInBatches("searchUserByEmails", emailList,
        batch -> () -> api.lookupUsers(authSession.getSessionToken(), null, batch, null, active));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public List<UserV2> listUsersByEmails(List<String> emailList, @Nullable Boolean local, @Nullable Boolean active) {
    String emails = String.join(",", emailList);
    V2UserList v2UserList = executeAndRetry("searchUserByEmails",
        () -> usersApi.v3UsersGet(null, emails, null, local, active, authSession.getSessionToken()));
    return this.getUsersOrEmpty(v2UserList);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<UserV2> listUsersByEmails(List<String> emailList) {
    String emails = String.join(",", emailList);
    V2UserList v2UserList = executeAndRetry("searchUserByEmails",
        () -> usersApi.v3UsersGet( null, emails, null, false, null, authSession.getSessionToken()));
    return this.getUsersOrEmpty(v2UserList);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<UserV2> listUsersByUsernames(List<String> usernameList, @Nullable Boolean active) {
    String usernames = String.join(",", usernameList);
    V2UserList v2UserList = executeAndRetry("searchUserByUsernames",
        () -> usersApi.v3UsersGet(null, null, usernames, true, active, authSession.getSessionToken()));
    return this.getUsersOrEmpty(v2UserList);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<UserV2> listUsersByUsernames(List<String> usernameList) {
    String usernames = String.join(",", usernameList);
    V2UserList v2UserList = executeAndRetry("searchUserByUsernames",
        () -> usersApi.v3UsersGet( null, null, usernames, true, null, authSession.getSessionToken()));
    return this.getUsersOrEmpty(v2UserList);
  }

  private List<UserV2> lookupUsersInBatches(String name, List<String> values,
      Function<List<String>, SupplierWithApiException<V5UserLookupList>> lookup) {
    // the server only deduplicates (ignoring case, which matters for emails) within a call, so do it
    // upfront to avoid repeats across batches. Blank values are dropped, a batch made only of them would be rejected
    // with a 400. Values are stripped as /pod/v3/users did, /v5/users would report " a@b.com" as invalid
    Set<String> seen = new HashSet<>();
    List<String> distinctValues = new ArrayList<>();
    for (String value : values) {
      String stripped = value == null ? null : value.strip();
      if (stripped != null && !stripped.isEmpty() && seen.add(stripped.toUpperCase(Locale.ROOT))) {
        distinctValues.add(stripped);
      }
    }
    if (distinctValues.isEmpty()) {
      return Collections.emptyList();
    }
    List<UserV2> users = new ArrayList<>();
    ApiRuntimeException firstRejection = null;
    boolean anyBatchAccepted = false;
    for (int i = 0; i < distinctValues.size(); i += LOOKUP_BATCH_SIZE) {
      List<String> batch = distinctValues.subList(i, Math.min(i + LOOKUP_BATCH_SIZE, distinctValues.size()));
      try {
        V5UserLookupList userLookupList = executeAndRetryUsers(name, lookup.apply(batch));
        if (userLookupList != null && userLookupList.getErrors() != null && !userLookupList.getErrors().isEmpty()) {
          log.debug("{} could not resolve {} values", name, userLookupList.getErrors().size());
        }
        users.addAll(this.getUsersOrEmpty(userLookupList));
        anyBatchAccepted = true;
      } catch (ApiRuntimeException e) {
        // a batch with no valid value is rejected with a 400, which only happens with malformed emails as uids are
        // already filtered: skip it so the other batches' users are kept, but raise it if no batch is
        // accepted, as it may also be a malformed request
        if (e.getCode() != HttpURLConnection.HTTP_BAD_REQUEST) {
          throw e;
        }
        log.warn("{} rejected a batch of {} values: {}", name, batch.size(), e.getResponseBody());
        if (firstRejection == null) {
          firstRejection = e;
        }
      }
    }
    if (!anyBatchAccepted) {
      throw firstRejection;
    }
    return users;
  }

  private List<UserV2> getUsersOrEmpty(V2UserList v2UserList) {
    if (v2UserList == null || v2UserList.getUsers() == null) {
      return Collections.emptyList();
    }

    return v2UserList.getUsers();
  }

  private List<UserV2> getUsersOrEmpty(V5UserLookupList userLookupList) {
    if (userLookupList == null || userLookupList.getUsers() == null) {
      return Collections.emptyList();
    }
    return userLookupList.getUsers().stream()
        .map(UserLookupMapper.INSTANCE::userLookupToUserV2)
        .collect(Collectors.toList());
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<UserV2> searchUsers(UserSearchQuery query, @Nullable Boolean local) {
    UserSearchResults results = executeAndRetry("searchUsers",
        () -> usersApi.v1UserSearchPost( null, null, local, authSession.getSessionToken(), query));
    return results.getUsers();
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<UserV2> searchUsers(UserSearchQuery query, @Nullable Boolean local,
      PaginationAttribute pagination) {
    UserSearchResults results = executeAndRetry("searchUsers",
        () -> usersApi.v1UserSearchPost(pagination.getSkip(), pagination.getLimit(), local, authSession.getSessionToken(), query));
    return results.getUsers();
  }

  /**
   * {@inheritDoc}
   */
  @Override
  @API(status = API.Status.EXPERIMENTAL)
  public Stream<UserV2> searchAllUsers(UserSearchQuery query, @Nullable Boolean local) {
    OffsetBasedPaginatedApi<UserV2> api =
        (offset, limit) -> searchUsers(query, local, new PaginationAttribute(offset, limit));
    return new OffsetBasedPaginatedService<>(api, PaginatedService.DEFAULT_PAGINATION_CHUNK_SIZE,
        PaginatedService.DEFAULT_PAGINATION_TOTAL_SIZE).stream();
  }

  /**
   * {@inheritDoc}
   */
  @Override
  @API(status = API.Status.EXPERIMENTAL)
  public Stream<UserV2> searchAllUsers(UserSearchQuery query, @Nullable Boolean local,
      StreamPaginationAttribute pagination) {
    OffsetBasedPaginatedApi<UserV2> api =
        (offset, limit) -> searchUsers(query, local, new PaginationAttribute(offset, limit));
    return new OffsetBasedPaginatedService<>(api, pagination.getChunkSize(), pagination.getTotalSize()).stream();
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void followUser(List<Long> followerIds, Long userId) {
    executeAndRetry("followUser",
        () -> userApi.v1UserUidFollowPost(authSession.getSessionToken(), userId,
            new FollowersList().followers(followerIds)));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public void unfollowUser(List<Long> followerIds, Long userId) {
    executeAndRetry("unfollowUser",
        () -> userApi.v1UserUidUnfollowPost(authSession.getSessionToken(), userId,
            new FollowersList().followers(followerIds)));
  }

  /**
   * Retrieve user details of a particular user.
   *
   * @param userId User Id
   * @return Details of the user.
   * @see <a href="https://developers.symphony.com/restapi/reference/get-user-v2">Get User v2</a>
   */
  public V2UserDetail getUserDetail(Long userId) {
    return executeAndRetry("getUserDetail",
        () -> userApi.v2AdminUserUidGet(authSession.getSessionToken(), userId));
  }

  /**
   * Retrieve all users in the company (pod).
   *
   * @return List of retrieved users
   * @see <a href="https://developers.symphony.com/restapi/reference/list-users-v2">List Users V2</a>
   * @deprecated Use {@link #listUsers(UserListFilter, Long, Integer)} instead, which pages on the user id.
   *             See the BDK 4.x migration guide for the differences.
   */
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public List<V2UserDetail> listUsersDetail() {
    return executeAndRetry("listUsersDetail",
        () -> userApi.v2AdminUserListGet(authSession.getSessionToken(), null, null));
  }

  /**
   * Retrieve all users in the company (pod).
   *
   * @param pagination The skip and limit for pagination.
   * @return List of retrieved users
   * @see <a href="https://developers.symphony.com/restapi/reference/list-users-v2">List Users V2</a>
   * @deprecated Use {@link #listUsers(UserListFilter, Long, Integer)} instead, which pages on the user id.
   *             See the BDK 4.x migration guide for the differences.
   */
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public List<V2UserDetail> listUsersDetail(PaginationAttribute pagination) {
    return executeAndRetry("listUsersDetail",
        () -> userApi.v2AdminUserListGet(authSession.getSessionToken(), pagination.getSkip(), pagination.getLimit()));
  }

  /**
   * Retrieve all users in the company (pod) and return in a {@link Stream} with default chunk size and total size equals 100.
   *
   * @return a {@link Stream} of retrieved users
   * @see <a href="https://developers.symphony.com/restapi/reference/list-users-v2">List Users V2</a>
   * @deprecated Use {@link #listAllUsers(UserListFilter)} instead, which pages on the user id.
   *             See the BDK 4.x migration guide for the differences.
   */
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public Stream<V2UserDetail> listAllUsersDetail() {
    OffsetBasedPaginatedApi<V2UserDetail> api = (offset, limit) -> listUsersDetail(new PaginationAttribute(offset, limit));
    return new OffsetBasedPaginatedService<>(api, PaginatedService.DEFAULT_PAGINATION_CHUNK_SIZE,
        PaginatedService.DEFAULT_PAGINATION_TOTAL_SIZE).stream();
  }

  /**
   * Retrieve all users in the company (pod) and return in a {@link Stream}.
   *
   * @param pagination The chunkSize and totalSize for pagination.
   * @return a {@link Stream} of retrieved users
   * @see <a href="https://developers.symphony.com/restapi/reference/list-users-v2">List Users V2</a>
   * @deprecated Use {@link #listAllUsers(UserListFilter, StreamPaginationAttribute)} instead, which pages on the user id.
   *             See the BDK 4.x migration guide for the differences.
   */
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public Stream<V2UserDetail> listAllUsersDetail(StreamPaginationAttribute pagination) {
    OffsetBasedPaginatedApi<V2UserDetail> api = (offset, limit) -> listUsersDetail(new PaginationAttribute(offset, limit));
    return new OffsetBasedPaginatedService<>(api, pagination.getChunkSize(), pagination.getTotalSize()).stream();
  }

  /**
   * Retrieve a list of users in the company (pod) by a filter.
   *
   * @param filter using to filter users by
   * @return List of retrieved users
   * @see <a href="https://developers.symphony.com/restapi/reference/find-users">Find Users V1</a>
   * @see com.symphony.bdk.core.service.user.constant.UserFeature
   * @deprecated Use {@link #listUsers(UserListFilter, Long, Integer)} instead, which pages on the user id.
   *             See the BDK 4.x migration guide for the differences.
   */
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public List<V2UserDetail> listUsersDetail(UserFilter filter) {
    List<UserDetail> userDetailList = executeAndRetry("listUsersDetail",
        () -> userApi.v1AdminUserFindPost(authSession.getSessionToken(), null, null, filter));
    return userDetailList.stream()
        .map(UserDetailMapper.INSTANCE::userDetailToV2UserDetail)
        .collect(Collectors.toList());
  }

  /**
   * Retrieve a list of users in the company (pod) by a filter.
   *
   * @param filter     using to filter users by.
   * @param pagination The skip and limit for pagination.
   * @return List of retrieved users
   * @see <a href="https://developers.symphony.com/restapi/reference/find-users">Find Users V1</a>
   * @see com.symphony.bdk.core.service.user.constant.UserFeature
   * @deprecated Use {@link #listUsers(UserListFilter, Long, Integer)} instead, which pages on the user id.
   *             See the BDK 4.x migration guide for the differences.
   */
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public List<V2UserDetail> listUsersDetail(UserFilter filter, PaginationAttribute pagination) {
    List<UserDetail> userDetailList = executeAndRetry("listUsersDetail",
        () -> userApi.v1AdminUserFindPost(authSession.getSessionToken(), pagination.getSkip(),
            pagination.getLimit(), filter));
    return userDetailList.stream()
        .map(UserDetailMapper.INSTANCE::userDetailToV2UserDetail)
        .collect(Collectors.toList());
  }

  /**
   * Retrieve all of users in the company (pod) by a filter and return in a {@link Stream} with default chunk size and total size equals 100.
   *
   * @param filter using to filter users by
   * @return a {@link Stream} of retrieved users
   * @see <a href="https://developers.symphony.com/restapi/reference/find-users">Find Users V1</a>
   * @see com.symphony.bdk.core.service.user.constant.UserFeature
   * @deprecated Use {@link #listAllUsers(UserListFilter)} instead, which pages on the user id.
   *             See the BDK 4.x migration guide for the differences.
   */
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public Stream<V2UserDetail> listAllUsersDetail(UserFilter filter) {
    OffsetBasedPaginatedApi<V2UserDetail> api = (offset, limit) -> listUsersDetail(filter, new PaginationAttribute(offset, limit));
    return new OffsetBasedPaginatedService<>(api, PaginatedService.DEFAULT_PAGINATION_CHUNK_SIZE,
        PaginatedService.DEFAULT_PAGINATION_TOTAL_SIZE).stream();
  }

  /**
   * Retrieve all of users in the company (pod) by a filter and return in a {@link Stream}.
   *
   * @param filter     using to filter users by.
   * @param pagination The chunkSize and totalSize for pagination.
   * @return a {@link Stream} of retrieved users
   * @see <a href="https://developers.symphony.com/restapi/reference#find-users">Find Users V1</a>
   * @see com.symphony.bdk.core.service.user.constant.UserFeature
   * @deprecated Use {@link #listAllUsers(UserListFilter, StreamPaginationAttribute)} instead, which pages on the user id.
   *             See the BDK 4.x migration guide for the differences.
   */
  @Deprecated
  @API(status = API.Status.DEPRECATED)
  public Stream<V2UserDetail> listAllUsersDetail(UserFilter filter,
      StreamPaginationAttribute pagination) {
    OffsetBasedPaginatedApi<V2UserDetail> api = (offset, limit) -> listUsersDetail(filter, new PaginationAttribute(offset, limit));
    return new OffsetBasedPaginatedService<>(api, pagination.getChunkSize(), pagination.getTotalSize()).stream();
  }

  /**
   * Retrieve one page of the users in the company (pod), ordered by user id. Requires the Administrator, Super
   * Administrator or User Provisioning role.
   * <p>
   * Each user comes with its profile, system information, roles and enabled entitlements. Apps, groups and disclaimers
   * are not returned, use {@link #getUserDetail(Long)} to get them for a given user.
   *
   * @param filter     criteria the returned users must match, all users are returned if null.
   * @param lastUserId {@link V5UserArrayResponse#getLastUserId()} of the previous page, to get the next one. The first
   *                   page is returned if null.
   * @param limit      maximum number of users to return, at least 1. Defaults to 50 if null. Values larger than 100,
   *                   the maximum accepted by the endpoint, are reduced to 100.
   * @return the page of users, {@link V5UserArrayResponse#getHasNext()} telling whether there is a next one.
   * @throws IllegalArgumentException if limit is lower than 1.
   * @throws IllegalStateException if this service was created without a {@link SbeUsersApi}.
   */
  public V5UserArrayResponse listUsers(@Nullable UserListFilter filter, @Nullable Long lastUserId,
      @Nullable Integer limit) {
    SbeUsersApi api = requireSbeUsersApi();
    if (limit != null && limit < 1) {
      throw new IllegalArgumentException("limit must be a strict positive integer");
    }
    UserListFilter listFilter = filter == null ? new UserListFilter() : filter;
    Integer cappedLimit = limit == null ? null : Math.min(limit, LIST_USERS_MAX_LIMIT);
    Long createdDateFrom =
        listFilter.getCreatedDateFrom() == null ? null : listFilter.getCreatedDateFrom().toEpochMilli();
    Long createdDateTo = listFilter.getCreatedDateTo() == null ? null : listFilter.getCreatedDateTo().toEpochMilli();
    return executeAndRetryUsers("listUsers",
        () -> api.listUsers(authSession.getSessionToken(), cappedLimit, lastUserId, listFilter.getRoles(),
            listFilter.getUserId(), listFilter.getActive(), createdDateFrom, createdDateTo,
            listFilter.getEnabledEntitlements(), listFilter.getDisabledEntitlements()));
  }

  /**
   * Retrieve the users in the company (pod) matching a filter, ordered by user id, and return them in a
   * {@link Stream} with default chunk size and total size equals 100. Use
   * {@link #listAllUsers(UserListFilter, StreamPaginationAttribute)} with a larger total size to retrieve more.
   * Requires the Administrator, Super Administrator or User Provisioning role.
   *
   * @param filter criteria the returned users must match, all users are returned if null.
   * @return a {@link Stream} of retrieved users
   * @throws IllegalStateException if this service was created without a {@link SbeUsersApi}.
   * @see #listUsers(UserListFilter, Long, Integer)
   */
  public Stream<V5UserResponse> listAllUsers(@Nullable UserListFilter filter) {
    return listAllUsers(filter, new StreamPaginationAttribute(PaginatedService.DEFAULT_PAGINATION_CHUNK_SIZE,
        PaginatedService.DEFAULT_PAGINATION_TOTAL_SIZE));
  }

  /**
   * Retrieve all the users in the company (pod) matching a filter, ordered by user id, and return them in a
   * {@link Stream}. Requires the Administrator, Super Administrator or User Provisioning role.
   *
   * @param filter     criteria the returned users must match, all users are returned if null.
   * @param pagination The chunkSize and totalSize for pagination. Chunks larger than 100 are reduced to 100.
   * @return a {@link Stream} of retrieved users
   * @throws IllegalArgumentException if the chunk size is lower than 1.
   * @throws IllegalStateException if this service was created without a {@link SbeUsersApi}.
   * @see #listUsers(UserListFilter, Long, Integer)
   */
  public Stream<V5UserResponse> listAllUsers(@Nullable UserListFilter filter, StreamPaginationAttribute pagination) {
    // fail upfront rather than when the stream is consumed
    requireSbeUsersApi();
    CursorBasedPaginatedApi<V5UserResponse> api = (after, limit) ->
        new UserArrayResponseAdapter(listUsers(filter, after == null ? null : Long.valueOf(after), limit));
    return new CursorBasedPaginatedService<>(api, pagination.getChunkSize(), pagination.getTotalSize()).stream();
  }

  /**
   * Add a role to an user.
   *
   * @param userId User Id
   * @param roleId Role Id
   * @see <a href="https://developers.symphony.com/restapi/reference#add-role">Add Role</a>
   */
  public void addRole(Long userId, StringId roleId) {
    executeAndRetry("addRole",
        () -> userApi.v1AdminUserUidRolesAddPost(authSession.getSessionToken(), userId, roleId));
  }

  /**
   * Add a role to an user.
   *
   * @param userId User Id
   * @param roleId Role Id
   * @see <a href="https://developers.symphony.com/restapi/reference#add-role">Add Role</a>
   */
  public void addRole(Long userId, RoleId roleId) {
    addRole(userId, new StringId().id(roleId.name()));
  }

  /**
   * List all roles in the pod
   *
   * @return List {@link RoleDetail} of all roles in the pod.
   * @see <a href="https://developers.symphony.com/restapi/reference#list-roles">List Roles</a>
   */
  public List<RoleDetail> listRoles() {
    return executeAndRetry("listRoles",
        () -> userApi.v1AdminSystemRolesListGet(authSession.getSessionToken()));
  }

  /**
   * Remove a role from an user.
   *
   * @param userId User Id
   * @param roleId Role Id
   * @see <a href="https://developers.symphony.com/restapi/reference#remove-role">Remove Role</a>
   */
  public void removeRole(Long userId, StringId roleId) {
    executeAndRetry("removeRole",
        () -> userApi.v1AdminUserUidRolesRemovePost(authSession.getSessionToken(), userId, roleId));
  }

  /**
   * Remove a role from an user.
   *
   * @param userId User Id
   * @param roleId Role Id
   * @see <a href="https://developers.symphony.com/restapi/reference#remove-role">Remove Role</a>
   */
  public void removeRole(Long userId, RoleId roleId) {
    removeRole(userId, new StringId().id(roleId.name()));
  }

  /**
   * Get the url of avatar of an user
   *
   * @param userId User Id
   * @return List of avatar urls of the user
   * @see <a href="https://developers.symphony.com/restapi/reference#user-avatar">User Avatar</a>
   */
  public List<Avatar> getAvatar(Long userId) {
    return executeAndRetry("getAvatar",
        () -> userApi.v1AdminUserUidAvatarGet(authSession.getSessionToken(), userId));
  }

  /**
   * Update avatar of an user
   *
   * @param userId User Id
   * @param image  The avatar image for the user profile picture.The image must be a base64-encoded.
   * @see <a href="https://developers.symphony.com/restapi/reference#update-user-avatar">Update User Avatar</a>
   */
  public void updateAvatar(Long userId, String image) {
    AvatarUpdate avatarUpdate = new AvatarUpdate().image(image);
    executeAndRetry("updateAvatar",
        () -> userApi.v1AdminUserUidAvatarUpdatePost(authSession.getSessionToken(), userId, avatarUpdate));
  }

  /**
   * Update avatar of an user
   *
   * @param userId User Id
   * @param image  The avatar image in bytes array for the user profile picture.
   * @see <a href="https://developers.symphony.com/restapi/reference#update-user-avatar">Update User Avatar</a>
   */
  public void updateAvatar(Long userId, byte[] image) {
    String imageBase64 = Base64.getEncoder().encodeToString(image);
    this.updateAvatar(userId, imageBase64);
  }

  /**
   * Update avatar of an user
   *
   * @param userId      User Id
   * @param imageStream The avatar image input stream for the user profile picture.
   * @see <a href="https://developers.symphony.com/restapi/reference#update-user-avatar">Update User Avatar</a>
   */
  public void updateAvatar(Long userId, InputStream imageStream) throws IOException {
    byte[] bytes = IOUtils.toByteArray(imageStream);
    this.updateAvatar(userId, bytes);
  }

  /**
   * Get disclaimer assigned to an user.
   *
   * @param userId User Id
   * @return Disclaimer assigned to the user.
   * @see <a href="https://developers.symphony.com/restapi/reference#user-disclaimer">User Disclaimer</a>
   */
  public Disclaimer getDisclaimer(Long userId) {
    return executeAndRetry("getDisclaimer",
        () -> userApi.v1AdminUserUidDisclaimerGet(authSession.getSessionToken(), userId));
  }

  /**
   * Unassign disclaimer from an user.
   *
   * @param userId User Id
   * @see <a href="https://developers.symphony.com/restapi/reference#unassign-user-disclaimer">Unassign User Disclaimer</a>
   */
  public void removeDisclaimer(Long userId) {
    executeAndRetry("removeDisclaimer",
        () -> userApi.v1AdminUserUidDisclaimerDelete(authSession.getSessionToken(), userId));
  }

  /**
   * Assign disclaimer to an user.
   *
   * @param userId       User Id
   * @param disclaimerId Disclaimer to be assigned
   * @see <a href="https://developers.symphony.com/restapi/reference#update-disclaimer">Update User Disclaimer</a>
   */
  public void addDisclaimer(Long userId, String disclaimerId) {
    StringId stringId = new StringId().id(disclaimerId);
    executeAndRetry("addDisclaimer",
        () -> userApi.v1AdminUserUidDisclaimerUpdatePost(authSession.getSessionToken(), userId, stringId));

  }

  /**
   * Get delegates assigned to an user.
   *
   * @param userId User Id
   * @return List of delegates assigned to an user.
   * @see <a href="https://developers.symphony.com/restapi/reference#delegates">User Delegates</a>
   */
  public List<Long> getDelegates(Long userId) {
    return executeAndRetry("getDelegates",
        () -> userApi.v1AdminUserUidDelegatesGet(authSession.getSessionToken(), userId));
  }

  /**
   * Update delegates assigned to an user.
   *
   * @param userId          User Id
   * @param delegatedUserId Delegated user Id to be assigned
   * @param actionEnum      Action to be performed
   * @see <a href="https://developers.symphony.com/restapi/reference#update-delegates">Update User Delegates</a>
   */
  public void udpateDelegates(Long userId, Long delegatedUserId,
      DelegateAction.ActionEnum actionEnum) {
    DelegateAction delegateAction = new DelegateAction().action(actionEnum).userId(delegatedUserId);
    executeAndRetry("udpateDelegates",
        () -> userApi.v1AdminUserUidDelegatesUpdatePost(authSession.getSessionToken(), userId, delegateAction));
  }

  /**
   * Get feature entitlements of an user.
   *
   * @param userId User Id
   * @return List of feature entitlements of the user.
   * @see <a href="https://developers.symphony.com/restapi/reference#features">User Features</a>
   */
  public List<Feature> getFeatureEntitlements(Long userId) {
    return executeAndRetry("getFeatureEntitlements",
        () -> userApi.v1AdminUserUidFeaturesGet(authSession.getSessionToken(), userId));
  }

  /**
   * Update feature entitlements of an user.
   *
   * @param userId   User Id
   * @param features List of feature entitlements to be updated
   * @see <a href="https://developers.symphony.com/restapi/reference#update-features">Update User Features</a>
   */
  public void updateFeatureEntitlements(Long userId, List<Feature> features) {
    executeAndRetry("updateFeatureEntitlements",
        () -> userApi.v1AdminUserUidFeaturesUpdatePost(authSession.getSessionToken(), userId, features));
  }

  /**
   * Get status of an user.
   *
   * @param userId User Id
   * @return Status of the user.
   * @see <a href="https://developers.symphony.com/restapi/reference#user-status">User Status</a>
   */
  public UserStatus getStatus(Long userId) {
    return executeAndRetry("getStatus",
        () -> userApi.v1AdminUserUidStatusGet(authSession.getSessionToken(), userId));
  }

  /**
   * Update the status of an user
   *
   * @param userId User Id
   * @param status Status to be updated to the user
   * @see <a href="https://developers.symphony.com/restapi/reference#update-user-status">Update User Status</a>
   */
  public void updateStatus(Long userId, UserStatus status) {
    executeAndRetry("updateStatus",
        () -> userApi.v1AdminUserUidStatusUpdatePost(authSession.getSessionToken(), userId, status));
  }

  /**
   * Returns the list of followers of a specific user.
   *
   * @param userId User Id
   * @return The list of followers of a specific user with the pagination information.
   * @see <a href="https://developers.symphony.com/restapi/v20.9/reference#list-user-followers">List User Followers</a>
   */
  public FollowersListResponse listUserFollowers(Long userId) {
    return executeAndRetry("listUserFollowers",
        () -> userApi.v1UserUidFollowersGet(authSession.getSessionToken(), userId, null, null, null));
  }

  /**
   * Returns the list of followers of a specific user.
   *
   * @param userId     User Id
   * @param pagination The range and limit for pagination.
   * @return The list of followers of a specific user with the pagination information.
   * @see <a href="https://developers.symphony.com/restapi/v20.9/reference#list-user-followers">List User Followers</a>
   */
  public FollowersListResponse listUserFollowers(Long userId, CursorPaginationAttribute pagination) {
    return listUserFollowers(userId, pagination.getLimit(), pagination.getBefore().toString(), pagination.getAfter().toString());
  }

  /**
   * Returns the {@link Stream} of followers of a specific user with default chunk size and total size equals 100.
   *
   * @param userId User Id
   * @return The {@link Stream} of followers of a specific user.
   * @see <a href="https://developers.symphony.com/restapi/v20.9/reference#list-user-followers">List User Followers</a>
   */
  @API(status = API.Status.EXPERIMENTAL)
  public Stream<Long> listAllUserFollowers(Long userId) {
    return listAllUserFollowers(userId, new StreamPaginationAttribute(PaginatedService.DEFAULT_PAGINATION_CHUNK_SIZE, PaginatedService.DEFAULT_PAGINATION_CHUNK_SIZE));
  }

  /**
   * Returns the {@link Stream} of followers of a specific user.
   *
   * @param userId     User Id
   * @param pagination The chunkSize and totalSize for pagination.
   * @return The {@link Stream} of followers of a specific user.
   * @see <a href="https://developers.symphony.com/restapi/v20.9/reference#list-user-followers">List User Followers</a>
   */
  @API(status = API.Status.EXPERIMENTAL)
  public Stream<Long> listAllUserFollowers(Long userId, StreamPaginationAttribute pagination) {
    CursorBasedPaginatedApi<Long> api =
        (after, limit) -> new FollowerListResponseAdapter(listUserFollowers(userId, limit, null, after));
    return new CursorBasedPaginatedService<>(api, pagination.getChunkSize(), pagination.getTotalSize()).stream();
  }

  private FollowersListResponse listUserFollowers(Long userId, Integer limit, String before, String after) {
    return executeAndRetry("listUserFollowers",
        () -> userApi.v1UserUidFollowersGet(authSession.getSessionToken(), userId, limit, before, after));
  }

  /**
   * Returns the list of users followed by a specific user.
   *
   * @param userId User Id
   * @return The list of users followed by a specific user with the pagination information.
   * @see <a href="https://developers.symphony.com/restapi/v20.9/reference#list-user-followers">List User Followers</a>
   */
  public FollowingListResponse listUsersFollowing(Long userId) {
    return executeAndRetry("listUsersFollowing",
        () -> userApi.v1UserUidFollowingGet(authSession.getSessionToken(), userId, null, null, null));
  }

  /**
   * Returns the list of users followed by a specific user.
   *
   * @param userId     User Id
   * @param pagination The range and limit for pagination.
   * @return The list of users followed by a specific user with the pagination information.
   * @see <a href="https://developers.symphony.com/restapi/v20.9/reference#list-users-followed">List Users Followed</a>
   */
  public FollowingListResponse listUsersFollowing(Long userId, CursorPaginationAttribute pagination) {
    return listUsersFollowing(userId, pagination.getLimit(), pagination.getBefore().toString(),
        pagination.getAfter().toString());
  }

  /**
   * Returns a {@link Stream} of users followed by a specific user with default chunk size and total size equals 100.
   *
   * @param userId User Id
   * @return a {@link Stream} of users followed by a specific user with the pagination information.
   * @see <a href="https://developers.symphony.com/restapi/v20.9/reference#list-user-followers">List User Followers</a>
   */
  @API(status = API.Status.EXPERIMENTAL)
  public Stream<Long> listAllUserFollowing(Long userId) {
    return listAllUserFollowing(userId, new StreamPaginationAttribute(PaginatedService.DEFAULT_PAGINATION_CHUNK_SIZE,
        PaginatedService.DEFAULT_PAGINATION_TOTAL_SIZE));
  }

  /**
   * Returns a {@link Stream} of users followed by a specific user.
   *
   * @param userId     User Id
   * @param pagination The chunkSize and totalSize for pagination.
   * @return a {@link Stream} of users followed by a specific user with the pagination information.
   * @see <a href="https://developers.symphony.com/restapi/v20.9/reference#list-user-followers">List User Followers</a>
   */
  @API(status = API.Status.EXPERIMENTAL)
  public Stream<Long> listAllUserFollowing(Long userId, StreamPaginationAttribute pagination) {
    CursorBasedPaginatedApi<Long> api =
        (after, limit) -> new FollowingListResponseAdapter(listUsersFollowing(userId, limit, null, after));
    return new CursorBasedPaginatedService<>(api, pagination.getChunkSize(), pagination.getTotalSize()).stream();
  }

  private FollowingListResponse listUsersFollowing(Long userId, Integer limit, String before, String after) {
    return executeAndRetry("listUsersFollowing",
        () -> userApi.v1UserUidFollowingGet(authSession.getSessionToken(), userId, limit, before, after));
  }

  /**
   * Creates a new user.
   *
   * @param payload User's details to create.
   * @return a {@link V2UserDetail} with created user details.
   * @see <a href="https://developers.symphony.com/restapi/reference#create-user-v2">Create User v2</a>
   */
  public V2UserDetail create(V2UserCreate payload) {
    return executeAndRetry("create",
        () -> userApi.v2AdminUserCreatePost(authSession.getSessionToken(), payload));
  }

  /**
   * Updates an existing user
   *
   * @param userId    User Id
   * @param payload   User's new attributes for update.
   * @return {@link V2UserDetail} with updated user details.
   * @see <a href="https://developers.symphony.com/restapi/reference#update-user-v2">Update User v2</a>
   */
  public V2UserDetail update(Long userId, V2UserAttributes payload) {
    return executeAndRetry("update",
        () -> userApi.v2AdminUserUidUpdatePost(authSession.getSessionToken(), userId, payload));
  }

  /**
   * Returns audit trail of actions performed by a privileged user in a given period of time.
   *
   * @param startTimestamp The start time of the period to retrieve the data.
   * @param endTimestamp   The end time of the period to retrieve the data.
   * @param pagination     The range and limit for pagination of data.
   * @param initiatorId    Privileged user id to list audit trail for.
   * @param role           Role to list audit trail for.
   * @return {@link V1AuditTrailInitiatorList} with items and pagination.
   * @see <a href="https://developers.symphony.com/restapi/reference#list-audit-trail-v1">List Audit Trail v1</a>
   */
  public V1AuditTrailInitiatorList listAuditTrail(Long startTimestamp, Long endTimestamp,
      CursorPaginationAttribute pagination, Long initiatorId, String role) {
    String before = pagination != null && pagination.getBefore() != null ? pagination.getBefore().toString() : null;
    String after = pagination != null && pagination.getAfter() != null ? pagination.getAfter().toString() : null;
    Integer limit = pagination != null ? pagination.getLimit() : null;

    return listAuditTrail(startTimestamp, endTimestamp, before, after, limit, initiatorId, role);
  }

  /**
   * Returns all audit trail of actions performed by a privileged user in a given period of time.
   *
   * @param startTimestamp The start time of the period to retrieve the data.
   * @param endTimestamp   The end time of the period to retrieve the data.
   * @param initiatorId    Privileged user id to list audit trail for.
   * @param role           Role to list audit trail for.
   * @param chunkSize      The max number of items to retrieve in a given endpoint call
   * @param maxItems       The max number of items to retrieve in total
   * @return a lazy stream of audit trail actions
   */
  @API(status = API.Status.EXPERIMENTAL)
  public Stream<V1AuditTrailInitiatorResponse> listAllAuditTrail(Long startTimestamp, Long endTimestamp,
      Long initiatorId, String role, Integer chunkSize, Integer maxItems) {
    final CursorBasedPaginatedApi<V1AuditTrailInitiatorResponse> paginatedApi =
        (after, limit) -> new AuditTrailInitiatorListAdapter(listAuditTrail(startTimestamp, endTimestamp, null, after, limit, initiatorId, role));

    return new CursorBasedPaginatedService<>(paginatedApi, chunkSize, maxItems).stream();
  }

  private V1AuditTrailInitiatorList listAuditTrail(Long startTimestamp, Long endTimestamp,
      String before, String after, Integer limit, Long initiatorId, String role) {
    return executeAndRetry("listAuditTrail",
        () -> auditTrailApi.v1AudittrailPrivilegeduserGet(authSession.getSessionToken(),
            authSession.getKeyManagerToken(), startTimestamp, endTimestamp, before, after, limit, initiatorId, role));
  }

  /**
   * Suspends a user account.
   * Calling this endpoint requires a service account with the User Provisioning role.
   *
   * @param userId  user id to suspend
   * @param reason  reason why the user has to be suspended
   * @param until   instant till when the user should be suspended
   * @see <a href="https://developers.symphony.com/restapi/reference#suspend-user-v1">Suspend User Account v1</a>
   */
  public void suspendUser(Long userId, String reason, Instant until) {
    UserSuspension userSuspension = new UserSuspension();
    userSuspension.setSuspended(true);
    userSuspension.setSuspensionReason(reason);
    userSuspension.setSuspendedUntil(until.toEpochMilli());
    executeAndRetry("suspendUser",
        () -> userApi.v1AdminUserUserIdSuspensionUpdatePut(authSession.getSessionToken(), userId, userSuspension));
  }

  /**
   * Re-activates a user account.
   * Calling this endpoint requires a service account with the User Provisioning role.
   *
   * @param userId  user id to reactivate
   * @see <a href="https://developers.symphony.com/restapi/reference#suspend-user-v1">Suspend User Account v1</a>
   */
  public void unsuspendUser(Long userId) {
    UserSuspension userSuspension = new UserSuspension();
    userSuspension.setSuspended(false);
    executeAndRetry("suspendUser",
        () -> userApi.v1AdminUserUserIdSuspensionUpdatePut(authSession.getSessionToken(), userId, userSuspension));
  }

  private <T> T executeAndRetry(String name, SupplierWithApiException<T> supplier) {
    return executeAndRetry(name, userApi.getApiClient().getBasePath(), supplier);
  }

  private <T> T executeAndRetryUsers(String name, SupplierWithApiException<T> supplier) {
    return executeAndRetry(name, requireSbeUsersApi().getApiClient().getBasePath(), supplier);
  }

  private SbeUsersApi requireSbeUsersApi() {
    if (sbeUsersApi == null) {
      throw new IllegalStateException("This UserService was created without a SbeUsersApi, which the /v5/users "
          + "endpoints require: use a constructor taking a SbeUsersApi built on ApiClientFactory#getUsersClient()");
    }
    return sbeUsersApi;
  }

  private <T> T executeAndRetry(String name, String address, SupplierWithApiException<T> supplier) {
    checkAuthSession(authSession);
    return RetryWithRecovery.executeAndRetry(retryBuilder, name, address, supplier);
  }

  private static class AuditTrailInitiatorListAdapter implements CursorPaginatedPayload<V1AuditTrailInitiatorResponse> {

    private V1AuditTrailInitiatorList payload;

    public AuditTrailInitiatorListAdapter(V1AuditTrailInitiatorList payload) {
      this.payload = payload;
    }

    @Override
    public String getNext() {
      if (payload.getPagination() != null && payload.getPagination().getCursors() != null) {
        return payload.getPagination().getCursors().getAfter();
      }
      return null;
    }

    @Override
    public List<V1AuditTrailInitiatorResponse> getData() {
      return payload.getItems();
    }
  }

  private static class FollowerListResponseAdapter implements CursorPaginatedPayload<Long> {

    private FollowersListResponse payload;

    public FollowerListResponseAdapter(FollowersListResponse payload) {
      this.payload = payload;
    }

    @Override
    public String getNext() {
      if (payload.getPagination() != null && payload.getPagination().getCursors() != null) {
        return payload.getPagination().getCursors().getAfter();
      }
      return null;
    }

    @Override
    public List<Long> getData() {
      return payload.getFollowers();
    }
  }

  private static class FollowingListResponseAdapter implements CursorPaginatedPayload<Long> {

    private FollowingListResponse payload;

    public FollowingListResponseAdapter(FollowingListResponse payload) {
      this.payload = payload;
    }

    @Override
    public String getNext() {
      if (payload.getPagination() != null && payload.getPagination().getCursors() != null) {
        return payload.getPagination().getCursors().getAfter();
      }
      return null;
    }

    @Override
    public List<Long> getData() {
      return payload.getFollowing();
    }
  }

  private static class UserArrayResponseAdapter implements CursorPaginatedPayload<V5UserResponse> {

    private V5UserArrayResponse payload;

    public UserArrayResponseAdapter(V5UserArrayResponse payload) {
      this.payload = payload;
    }

    @Override
    public String getNext() {
      if (Boolean.TRUE.equals(payload.getHasNext()) && payload.getLastUserId() != null) {
        return payload.getLastUserId().toString();
      }
      return null;
    }

    @Override
    public List<V5UserResponse> getData() {
      return payload.getUsers();
    }
  }
}
