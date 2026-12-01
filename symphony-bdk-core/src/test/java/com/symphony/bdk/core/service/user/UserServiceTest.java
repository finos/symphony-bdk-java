package com.symphony.bdk.core.service.user;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.retry.RetryWithRecoveryBuilder;
import com.symphony.bdk.core.service.pagination.model.CursorPaginationAttribute;
import com.symphony.bdk.core.service.pagination.model.PaginationAttribute;
import com.symphony.bdk.core.service.pagination.model.StreamPaginationAttribute;
import com.symphony.bdk.core.service.user.constant.RoleId;
import com.symphony.bdk.core.service.user.constant.UserFeature;
import com.symphony.bdk.core.service.user.mapper.UserDetailMapper;
import com.symphony.bdk.core.service.user.model.UserListFilter;
import com.symphony.bdk.core.test.JsonHelper;
import com.symphony.bdk.core.test.MockApiClient;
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
import com.symphony.bdk.gen.api.model.UserAttributes;
import com.symphony.bdk.gen.api.model.UserDetail;
import com.symphony.bdk.gen.api.model.UserFilter;
import com.symphony.bdk.gen.api.model.V5UserResponse;
import com.symphony.bdk.gen.api.model.UserSearchFilter;
import com.symphony.bdk.gen.api.model.UserSearchQuery;
import com.symphony.bdk.gen.api.model.UserStatus;
import com.symphony.bdk.gen.api.model.UserSuspension;
import com.symphony.bdk.gen.api.model.UserV2;
import com.symphony.bdk.gen.api.model.V1AuditTrailInitiatorList;
import com.symphony.bdk.gen.api.model.V1AuditTrailInitiatorResponse;
import com.symphony.bdk.gen.api.model.V2UserAttributes;
import com.symphony.bdk.gen.api.model.V2UserCreate;
import com.symphony.bdk.gen.api.model.V2UserDetail;
import com.symphony.bdk.http.api.ApiClient;
import com.symphony.bdk.http.api.ApiException;
import com.symphony.bdk.http.api.ApiRuntimeException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.verification.VerificationMode;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

class UserServiceTest {
  private static final String V2_USER_DETAIL_BY_ID = "/pod/v2/admin/user/{uid}";
  private static final String V2_USER_LIST = "/pod/v2/admin/user/list";
  private static final String V2_USER_CREATE = "/pod/v2/admin/user/create";
  private static final String V2_USER_UPDATE = "/pod/v2/admin/user/{uid}/update";
  private static final String USER_FIND = "/pod/v1/admin/user/find";
  private static final String ADD_ROLE_TO_USER = "/pod/v1/admin/user/{uid}/roles/add";
  private static final String REMOVE_ROLE_FROM_USER = "/pod/v1/admin/user/{uid}/roles/remove";
  private static final String LIST_ROLES = "/pod/v1/admin/system/roles/list";
  private static final String GET_AVATAR_FROM_USER = "/pod/v1/admin/user/{uid}/avatar";
  private static final String UPDATE_AVATAR_OF_USER = "/pod/v1/admin/user/{uid}/avatar/update";
  private static final String GET_DISCLAIMER_OF_USER = "/pod/v1/admin/user/{uid}/disclaimer";
  private static final String UNASSIGN_DISCLAIMER_FROM_USER = "/pod/v1/admin/user/{uid}/disclaimer";
  private static final String ASSIGN_DISCLAIMER_TO_USER = "/pod/v1/admin/user/{uid}/disclaimer/update";
  private static final String GET_DELEGATE_OF_USER = "/pod/v1/admin/user/{uid}/delegates";
  private static final String UPDATE_DELEGATE_OF_USER = "/pod/v1/admin/user/{uid}/delegates/update";
  private static final String GET_FEATURE_ENTITLEMENTS_OF_USER = "/pod/v1/admin/user/{uid}/features";
  private static final String UPDATE_FEATURE_ENTITLEMENTS_OF_USER = "/pod/v1/admin/user/{uid}/features/update";
  private static final String GET_STATUS_OF_USER = "/pod/v1/admin/user/{uid}/status";
  private static final String UPDATE_STATUS_OF_USER = "/pod/v1/admin/user/{uid}/status/update";
  private static final String SEARCH_USERS_V3 = "/pod/v3/users";
  private static final String LOOKUP_USERS_V5 = "/v5/users";
  private static final String LIST_USERS_V5 = "/v5/users/list";
  private static final String SEARCH_USER_BY_QUERY = "/pod/v1/user/search";
  private static final String V1_USER_FOLLOW = "/pod/v1/user/{uid}/follow";
  private static final String V1_USER_UNFOLLOW = "/pod/v1/user/{uid}/unfollow";
  private static final String V1_LIST_FOLLOWERS = "/pod/v1/user/{uid}/followers";
  private static final String V1_LIST_FOLLOWING = "/pod/v1/user/{uid}/following";
  private static final String V1_AUDIT_TRAIL_PRIVILEGED_USER = "/agent/v1/audittrail/privilegeduser";
  private static final String SUSPEND_USER = "/pod/v1/admin/user/{uid}/suspension/update";
  private static final String MISSING_REQUIRED_PARAMETER_EXCEPTION_MESSAGE = "Missing the required parameter '%s' when calling %s";

  private UserService service;
  private UserApi spiedUserApi;
  private MockApiClient mockApiClient;
  private UsersApi spiedUsersApi;
  private AuditTrailApi spiedAuditTrailApi;
  private SbeUsersApi spiedSbeUsersApi;
  private AuthSession authSession;

  @BeforeEach
  void init() {
    this.mockApiClient = new MockApiClient();
    this.authSession = mock(AuthSession.class);

    ApiClient podClient = mockApiClient.getApiClient("/pod");
    ApiClient agentClient = mockApiClient.getApiClient("/agent");
    ApiClient usersClient = mockApiClient.getApiClient("");
    this.spiedUserApi = spy(new UserApi(podClient));
    this.spiedUsersApi = spy(new UsersApi(podClient));
    this.spiedAuditTrailApi = spy(new AuditTrailApi(agentClient));
    this.spiedSbeUsersApi = spy(new SbeUsersApi(usersClient));
    this.service = new UserService(this.spiedUserApi, spiedUsersApi, this.spiedAuditTrailApi, this.spiedSbeUsersApi, authSession,
        new RetryWithRecoveryBuilder());

    when(authSession.getSessionToken()).thenReturn("1234");
    when(authSession.getKeyManagerToken()).thenReturn("1234");
  }

  @Test
  void nonOboEndpointShouldThrowExceptionInOboMode() {
    this.service = new UserService(this.spiedUserApi, spiedUsersApi, this.spiedAuditTrailApi, this.spiedSbeUsersApi,
        new RetryWithRecoveryBuilder());
    assertThrows(IllegalStateException.class, () -> this.service.getUserDetail(1234L));
  }

  @Test
  void listUsersByIdOboMode() throws IOException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(SEARCH_USERS_V3, response);

    List<UserV2> users = this.service.obo(this.authSession).listUsersByIds(Collections.singletonList(1234L));
    assertEquals(users.size(), 1);
  }

  @Test
  void listUsersByIdWithActiveOboMode() throws IOException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);

    List<UserV2> users = this.service.obo(this.authSession).listUsersByIds(Collections.singletonList(1234L), null);
    assertEquals(users.size(), 1);
  }

  @Test
  void constructorsWithoutSbeUsersApiKeepV3Lookups() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(SEARCH_USERS_V3, response);
    UserService botService = new UserService(this.spiedUserApi, spiedUsersApi, this.spiedAuditTrailApi, authSession,
        new RetryWithRecoveryBuilder());
    UserService oboService = new UserService(this.spiedUserApi, spiedUsersApi, this.spiedAuditTrailApi,
        new RetryWithRecoveryBuilder());

    assertEquals(1, botService.listUsersByIds(Collections.singletonList(1234L)).size());
    assertEquals(1, botService.listUsersByEmails(Collections.singletonList("tibot@symphony.com")).size());
    assertEquals(1, botService.listUsersByUsernames(Collections.singletonList("tibot"), true).size());
    assertEquals(1, oboService.obo(authSession).listUsersByIds(Collections.singletonList(1234L)).size());
    verify(spiedUsersApi, times(2)).v3UsersGet(eq("1234"), isNull(), isNull(), eq(false), isNull(), eq("1234"));
  }

  @Test
  void v5MethodsWithoutSbeUsersApiFail() {
    UserService botService = new UserService(this.spiedUserApi, spiedUsersApi, this.spiedAuditTrailApi, authSession,
        new RetryWithRecoveryBuilder());
    OboUserService oboService = new UserService(this.spiedUserApi, spiedUsersApi, this.spiedAuditTrailApi,
        new RetryWithRecoveryBuilder()).obo(authSession);

    assertThrows(IllegalStateException.class,
        () -> botService.listUsersByIds(Collections.singletonList(1234L), null));
    assertThrows(IllegalStateException.class,
        () -> botService.listUsersByEmails(Collections.singletonList("tibot@symphony.com"), null));
    assertThrows(IllegalStateException.class, () -> botService.listUsers(null, null, null));
    assertThrows(IllegalStateException.class, () -> botService.listAllUsers(null));
    assertThrows(IllegalStateException.class,
        () -> botService.listAllUsers(null, new StreamPaginationAttribute(10, 10)));
    assertThrows(IllegalStateException.class,
        () -> oboService.listUsersByIds(Collections.singletonList(1234L), null));
    assertThrows(IllegalStateException.class,
        () -> oboService.listUsersByEmails(Collections.singletonList("tibot@symphony.com"), null));
  }

  @Test
  void oboUserServiceDefaultLookupsDelegateToLocalOverloads() {
    OboUserService oboUserService = mock(OboUserService.class, CALLS_REAL_METHODS);
    List<UserV2> users = Collections.singletonList(new UserV2().id(1234L));
    doReturn(users).when(oboUserService).listUsersByIds(Collections.singletonList(1234L), false, true);
    doReturn(users).when(oboUserService)
        .listUsersByEmails(Collections.singletonList("tibot@symphony.com"), false, null);

    assertEquals(users, oboUserService.listUsersByIds(Collections.singletonList(1234L), true));
    assertEquals(users, oboUserService.listUsersByEmails(Collections.singletonList("tibot@symphony.com"), null));
  }

  @Test
  void getUserDetailByUidTest() throws IOException {
    String response = JsonHelper.readFromClasspath("/user/user_detail.json");
    this.mockApiClient.onGet(V2_USER_DETAIL_BY_ID.replace("{uid}", "1234"), response);

    V2UserDetail userDetail = this.service.getUserDetail(1234L);

    assertEquals(userDetail.getUserAttributes().getCompanyName(), "Company");
    assertEquals(userDetail.getUserAttributes().getUserName(), "johndoe");
    assertEquals(V2UserAttributes.AccountTypeEnum.NORMAL, userDetail.getUserAttributes().getAccountType());
    assertEquals(userDetail.getRoles().size(), 6);
  }

  @Test
  void getUserDetailWithUnknownAccountType() throws IOException {
    String response = JsonHelper.readFromClasspath("/user/user_detail_unknown_account_type.json");
    this.mockApiClient.onGet(V2_USER_DETAIL_BY_ID.replace("{uid}", "1234"), response);

    V2UserDetail userDetail = this.service.getUserDetail(1234L);

    assertEquals(userDetail.getUserAttributes().getCompanyName(), "Company");
    assertEquals(userDetail.getUserAttributes().getUserName(), "johndoe");
    assertNull(userDetail.getUserAttributes().getAccountType());
    assertEquals(userDetail.getRoles().size(), 6);
  }

  @Test
  void listUsersDetailTest() throws IOException {
    String responseV2 = JsonHelper.readFromClasspath("/user/list_users_detail_v2.json");
    this.mockApiClient.onGet(V2_USER_LIST, responseV2);
    List<V2UserDetail> userDetails = this.service.listUsersDetail();

    assertEquals(userDetails.size(), 5);
    assertEquals(userDetails.get(0).getUserAttributes().getUserName(), "agentservice");
    assertEquals(userDetails.get(1).getUserAttributes().getUserName(), "bot.user1");
  }

  @Test
  void listUsersDetailTestFailed() {
    this.mockApiClient.onGet(400, V2_USER_LIST, "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.listUsersDetail());
  }

  @Test
  void listUsersDetailSkipLimitTest() throws IOException {
    String responseV2 = JsonHelper.readFromClasspath("/user/list_users_detail_v2.json");
    this.mockApiClient.onGet(V2_USER_LIST, responseV2);
    List<V2UserDetail> userDetails = this.service.listUsersDetail(new PaginationAttribute(0, 100));

    assertEquals(userDetails.size(), 5);
    assertEquals(userDetails.get(0).getUserAttributes().getUserName(), "agentservice");
    assertEquals(userDetails.get(1).getUserAttributes().getUserName(), "bot.user1");
  }

  @Test
  void listAllUsersDetailTest() throws IOException {
    String responseV2 = JsonHelper.readFromClasspath("/user/list_users_detail_v2.json");
    this.mockApiClient.onGet(V2_USER_LIST, responseV2);
    List<V2UserDetail> userDetails = this.service.listAllUsersDetail().collect(Collectors.toList());

    assertEquals(userDetails.size(), 5);
    assertEquals(userDetails.get(0).getUserAttributes().getUserName(), "agentservice");
    assertEquals(userDetails.get(1).getUserAttributes().getUserName(), "bot.user1");
  }

  @Test
  void listAllUsersDetailPaginationTest() throws IOException {
    String responseV2 = JsonHelper.readFromClasspath("/user/list_users_detail_v2.json");
    this.mockApiClient.onGet(V2_USER_LIST, responseV2);
    List<V2UserDetail> userDetails =
        this.service.listAllUsersDetail(new StreamPaginationAttribute(100, 100)).collect(Collectors.toList());

    assertEquals(userDetails.size(), 5);
    assertEquals(userDetails.get(0).getUserAttributes().getUserName(), "agentservice");
    assertEquals(userDetails.get(1).getUserAttributes().getUserName(), "bot.user1");
  }

  @Test
  void listUsersDetailByFilterTest() throws IOException {
    String responseV1 = JsonHelper.readFromClasspath("/user/list_users_detail_v1.json");

    this.mockApiClient.onPost(USER_FIND, responseV1);
    UserFilter userFilter = new UserFilter();
    List<V2UserDetail> userDetails = this.service.listUsersDetail(userFilter);

    assertEquals(userDetails.size(), 4);
    assertEquals(userDetails.get(2).getUserAttributes().getUserName(), "bot.user");
    assertEquals(userDetails.get(3).getUserAttributes().getUserName(), "nexus.user");
  }

  @Test
  void listUsersDetailByFilterTestFailed() {
    this.mockApiClient.onPost(400, USER_FIND, "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.listUsersDetail(new UserFilter()));
  }

  @Test
  void listUsersDetailByFilterSkipLimitTest() throws IOException {
    String responseV1 = JsonHelper.readFromClasspath("/user/list_users_detail_v1.json");

    this.mockApiClient.onPost(USER_FIND, responseV1);
    UserFilter userFilter = new UserFilter();
    List<V2UserDetail> userDetails = this.service.listUsersDetail(userFilter, new PaginationAttribute(0, 100));

    assertEquals(userDetails.size(), 4);
    assertEquals(userDetails.get(2).getUserAttributes().getUserName(), "bot.user");
    assertEquals(userDetails.get(3).getUserAttributes().getUserName(), "nexus.user");
  }

  @Test
  void listAllUsersDetailByFilterTest() throws IOException {
    String responseV1 = JsonHelper.readFromClasspath("/user/list_users_detail_v1.json");

    this.mockApiClient.onPost(USER_FIND, responseV1);
    UserFilter userFilter = new UserFilter();
    List<V2UserDetail> userDetails = this.service.listAllUsersDetail(userFilter).collect(Collectors.toList());

    assertEquals(userDetails.size(), 4);
    assertEquals(userDetails.get(2).getUserAttributes().getUserName(), "bot.user");
    assertEquals(userDetails.get(3).getUserAttributes().getUserName(), "nexus.user");
  }

  @Test
  void listAllUsersDetailByFilterPaginationTest() throws IOException {
    String responseV1 = JsonHelper.readFromClasspath("/user/list_users_detail_v1.json");

    this.mockApiClient.onPost(USER_FIND, responseV1);
    UserFilter userFilter = new UserFilter();
    List<V2UserDetail> userDetails =
        this.service.listAllUsersDetail(userFilter, new StreamPaginationAttribute(100, 100))
            .collect(Collectors.toList());

    assertEquals(userDetails.size(), 4);
    assertEquals(userDetails.get(2).getUserAttributes().getUserName(), "bot.user");
    assertEquals(userDetails.get(3).getUserAttributes().getUserName(), "nexus.user");
  }

  @Test
  void addRoleToUserTest() throws ApiException {
    this.mockApiClient.onPost(ADD_ROLE_TO_USER.replace("{uid}", "1234"),
        "{\"format\": \"TEXT\", \"message\": \"Role added\"}");

    this.service.addRole(1234L, RoleId.INDIVIDUAL);

    verify(spiedUserApi).v1AdminUserUidRolesAddPost(eq("1234"), eq(1234L), eq(new StringId().id("INDIVIDUAL")));
  }

  @Test
  void addRoleToUserTestFailed() {
    this.mockApiClient.onPost(400, ADD_ROLE_TO_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.addRole(1234L, RoleId.INDIVIDUAL));
  }

  @Test
  void removeRoleFromUserTest() throws ApiException {
    this.mockApiClient.onPost(REMOVE_ROLE_FROM_USER.replace("{uid}", "1234"),
        "{\"format\": \"TEXT\", \"message\": \"Role removed\"}");

    this.service.removeRole(1234L, RoleId.INDIVIDUAL);

    verify(spiedUserApi).v1AdminUserUidRolesRemovePost(eq("1234"), eq(1234L), eq(new StringId().id("INDIVIDUAL")));
  }

  @Test
  void removeRoleFromUserTestFailed() {
    this.mockApiClient.onPost(400, REMOVE_ROLE_FROM_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.removeRole(1234L, RoleId.INDIVIDUAL));
  }

  @Test
  void listRoles() throws IOException {
    String response = JsonHelper.readFromClasspath("/roles/list_roles.json");
    this.mockApiClient.onGet(LIST_ROLES, response);
    List<RoleDetail> roleDetails = this.service.listRoles();

    assertEquals(12, roleDetails.size());
    assertEquals("Content Management", roleDetails.get(0).getName());
  }


  @Test
  void listRolesTestFailed() {
    this.mockApiClient.onGet(400, LIST_ROLES, "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.listRoles());
  }

  @Test
  void getAvatarFromUser() {
    this.mockApiClient.onGet(GET_AVATAR_FROM_USER.replace("{uid}", "1234"), "[\n"
        + "  {\n"
        + "    \"size\": \"600\",\n"
        + "    \"url\": \"../avatars/acme/600/7215545057281/3gXMhglCCTwLPL9JAprnyHzYn5-PR49-wYDG814n1g8.png\"\n"
        + "  },\n"
        + "  {\n"
        + "    \"size\": \"150\",\n"
        + "    \"url\": \"../avatars/acme/150/7215545057281/3gXMhglCCTwLPL9JAprnyHzYn5-PR49-wYDG814n1g8.png\"\n"
        + "  }\n"
        + "]");

    List<Avatar> avatars = this.service.getAvatar(1234L);

    assertEquals(avatars.size(), 2);
    assertEquals(avatars.get(0).getSize(), "600");
    assertEquals(avatars.get(1).getSize(), "150");
  }

  @Test
  void getAvatarFromUserTestFailed() {
    this.mockApiClient.onGet(400, GET_AVATAR_FROM_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.getAvatar(1234L));
  }

  @Test
  void updateAvatarOfUserTest() throws ApiException, IOException {
    this.mockApiClient.onPost(UPDATE_AVATAR_OF_USER.replace("{uid}", "1234"),
        "{\"format\": \"TEXT\", \"message\": \"OK\"}");
    String avatar = "iVBORw0KGgoAAAANSUhEUgAAAJgAAAAoCAMAAAA11s";
    byte[] bytes = avatar.getBytes();
    InputStream inputStream = new ByteArrayInputStream(bytes);

    this.service.updateAvatar(1234L, avatar);
    this.service.updateAvatar(1234L, bytes);
    this.service.updateAvatar(1234L, inputStream);

    verify(spiedUserApi).v1AdminUserUidAvatarUpdatePost(eq("1234"), eq(1234L),
        eq(new AvatarUpdate().image("iVBORw0KGgoAAAANSUhEUgAAAJgAAAAoCAMAAAA11s")));
    verify(spiedUserApi, times(2)).v1AdminUserUidAvatarUpdatePost(eq("1234"), eq(1234L),
        eq(new AvatarUpdate().image(Base64.getEncoder().encodeToString(bytes))));

  }

  @Test
  void updateAvatarOfUserTestFailed() {
    this.mockApiClient.onPost(400, UPDATE_AVATAR_OF_USER.replace("{uid}", "1234"), "{}");
    String avatar = "iVBORw0KGgoAAAANSUhEUgAAAJgAAAAoCAMAAAA11s";
    byte[] bytes = avatar.getBytes();
    InputStream inputStream = new ByteArrayInputStream(bytes);

    assertThrows(ApiRuntimeException.class, () -> this.service.updateAvatar(1234L, avatar));
    assertThrows(ApiRuntimeException.class, () -> this.service.updateAvatar(1234L, bytes));
    assertThrows(ApiRuntimeException.class, () -> this.service.updateAvatar(1234L, inputStream));
  }

  @Test
  void getDisclaimerAssignedToUserTest() {
    this.mockApiClient.onGet(GET_DISCLAIMER_OF_USER.replace("{uid}", "1234"), "{\n"
        + "  \"id\": \"571d2052e4b042aaf06d2e7a\",\n"
        + "  \"name\": \"Enterprise Disclaimer\",\n"
        + "  \"content\": \"This is a disclaimer for the enterprise.\",\n"
        + "  \"frequencyInHours\": 24,\n"
        + "  \"isDefault\": false,\n"
        + "  \"isActive\": true,\n"
        + "  \"createdDate\": 1461526610846,\n"
        + "  \"modifiedDate\": 1461526610846\n"
        + "}");

    Disclaimer disclaimer = this.service.getDisclaimer(1234L);
    assertEquals(disclaimer.getName(), "Enterprise Disclaimer");
    assertEquals(disclaimer.getIsActive(), true);
    assertEquals(disclaimer.getIsDefault(), false);
  }

  @Test
  void getDisclaimerAssignedToUserTestFailed() {
    this.mockApiClient.onGet(400, GET_DISCLAIMER_OF_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.getDisclaimer(1234L));
  }

  @Test
  void unAssignDisclaimerFromUserTest() throws ApiException {
    this.mockApiClient.onDelete(UNASSIGN_DISCLAIMER_FROM_USER.replace("{uid}", "1234"), "{}");

    this.service.removeDisclaimer(1234L);

    verify(spiedUserApi).v1AdminUserUidDisclaimerDelete("1234", 1234L);
  }

  @Test
  void unAssignDisclaimerFromUserTestFailed() {
    this.mockApiClient.onDelete(400, UNASSIGN_DISCLAIMER_FROM_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.removeDisclaimer(1234L));
  }

  @Test
  void assignDisclaimerToUserTest() throws ApiException {
    this.mockApiClient.onPost(ASSIGN_DISCLAIMER_TO_USER.replace("{uid}", "1234"), "{}");

    this.service.addDisclaimer(1234L, "disclaimer");

    verify(spiedUserApi).v1AdminUserUidDisclaimerUpdatePost(eq("1234"), eq(1234L), eq(new StringId().id("disclaimer")));
  }

  @Test
  void assignDisclaimerToUserTestFailed() {
    this.mockApiClient.onPost(400, ASSIGN_DISCLAIMER_TO_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.addDisclaimer(1234L, "disclaimer"));
  }

  @Test
  void getDelegatesAssignedToUserTest() {
    this.mockApiClient.onGet(GET_DELEGATE_OF_USER.replace("{uid}", "1234"), "[7215545078461]");

    List<Long> delegates = this.service.getDelegates(1234L);

    assertEquals(delegates.size(), 1);
    assertEquals(delegates.get(0), 7215545078461L);
  }

  @Test
  void getDelegatesAssignedToUserTestFailed() {
    this.mockApiClient.onGet(400, GET_DELEGATE_OF_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.getDelegates(1234L));
  }

  @Test
  void updateDelegatesAssignedToUserTest() throws ApiException {
    this.mockApiClient.onPost(UPDATE_DELEGATE_OF_USER.replace("{uid}", "1234"), "{}");

    this.service.udpateDelegates(1234L, 1234L, DelegateAction.ActionEnum.ADD);

    verify(spiedUserApi).v1AdminUserUidDelegatesUpdatePost(
        eq("1234"),
        eq(1234L),
        eq(new DelegateAction().action(DelegateAction.ActionEnum.ADD).userId(1234L)));
  }

  @Test
  void updateDelegatesAssignedToUserTestFailed() {
    this.mockApiClient.onPost(400, UPDATE_DELEGATE_OF_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class,
        () -> this.service.udpateDelegates(1234L, 1234L, DelegateAction.ActionEnum.ADD));
  }

  @Test
  void getFeatureEntitlementsOfUserTest() {
    this.mockApiClient.onGet(GET_FEATURE_ENTITLEMENTS_OF_USER.replace("{uid}", "1234"), "[\n"
        + "  {\n"
        + "    \"entitlment\": \"canCreatePublicRoom\",\n"
        + "    \"enabled\": true\n"
        + "  },\n"
        + "  {\n"
        + "    \"entitlment\": \"isExternalRoomEnabled\",\n"
        + "    \"enabled\": false\n"
        + "  },\n"
        + "  {\n"
        + "    \"entitlment\": \"delegatesEnabled\",\n"
        + "    \"enabled\": true\n"
        + "  },\n"
        + "  {\n"
        + "    \"entitlment\": \"isExternalIMEnabled\",\n"
        + "    \"enabled\": true\n"
        + "  }\n"
        + "]");

    List<Feature> features = this.service.getFeatureEntitlements(1234L);

    assertEquals(features.size(), 4);
    assertEquals(features.get(0).getEntitlment(), UserFeature.canCreatePublicRoom.name());
    assertEquals(features.get(1).getEnabled(), false);
  }

  @Test
  void getFeatureEntitlementsOfUserTestFailed() {
    this.mockApiClient.onGet(400, GET_FEATURE_ENTITLEMENTS_OF_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.getFeatureEntitlements(1234L));
  }

  @Test
  void updateFeatureEntitlementsOfUserTest() throws ApiException {
    this.mockApiClient.onPost(UPDATE_FEATURE_ENTITLEMENTS_OF_USER.replace("{uid}", "1234"), "{}");
    List<Feature> features = Collections.singletonList(new Feature().entitlment("delegatesEnabled").enabled(true));

    this.service.updateFeatureEntitlements(1234L, features);

    verify(spiedUserApi).v1AdminUserUidFeaturesUpdatePost("1234", 1234L, features);
  }

  @Test
  void updateFeatureEntitlementsOfUserTestFailed() {
    this.mockApiClient.onPost(400, UPDATE_FEATURE_ENTITLEMENTS_OF_USER.replace("{uid}", "1234"),
        "{}");
    List<Feature> features = Collections.singletonList(new Feature().entitlment("delegatesEnabled").enabled(true));
    assertThrows(ApiRuntimeException.class, () -> this.service.updateFeatureEntitlements(1234L, features));
  }

  @Test
  void getStatusOfUserTest() {
    this.mockApiClient.onGet(GET_STATUS_OF_USER.replace("{uid}", "1234"), "{\"status\": \"ENABLED\"}");

    UserStatus userStatus = this.service.getStatus(1234L);

    assertEquals(userStatus.getStatus(), UserStatus.StatusEnum.ENABLED);
  }

  @Test
  void getStatusOfUserTestFailed() {
    this.mockApiClient.onGet(400, GET_STATUS_OF_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.getStatus(1234L));
  }

  @Test
  void updateStatusOfUserTest() throws ApiException {
    this.mockApiClient.onPost(UPDATE_STATUS_OF_USER.replace("{uid}", "1234"), "{}");
    UserStatus userStatus = new UserStatus().status(UserStatus.StatusEnum.ENABLED);

    this.service.updateStatus(1234L, userStatus);

    verify(spiedUserApi).v1AdminUserUidStatusUpdatePost("1234", 1234L, userStatus);
  }

  @Test
  void updateStatusOfUserTestFailed() {
    this.mockApiClient.onPost(400, UPDATE_STATUS_OF_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.updateStatus(1234L,
        new UserStatus().status(UserStatus.StatusEnum.ENABLED)));
  }

  @Test
  void lookupUsersTest() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);

    List<UserV2> users1 = this.service.listUsersByIds(Collections.singletonList(1234L), true);

    assertEquals(users1.size(), 1);
    assertEquals(users1.get(0).getDisplayName(), "Test Bot");
    assertEquals(UserV2.AccountTypeEnum.SYSTEM, users1.get(0).getAccountType());
    assertEquals(2, users1.get(0).getAvatars().size());
    assertEquals("small", users1.get(0).getAvatars().get(1).getSize());

    List<UserV2> users2 = this.service.listUsersByEmails(Collections.singletonList("tibot@symphony.com"), true);

    assertEquals(users2.size(), 1);
    assertEquals(users2.get(0).getUsername(), "tibot");
    verify(spiedUsersApi, never()).v3UsersGet(any(), any(), any(), any(), any(), any());
  }

  @Test
  void lookupUsersWithoutActiveCallsV3() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(SEARCH_USERS_V3, response);

    List<UserV2> users3 = this.service.listUsersByUsernames(Collections.singletonList("tibot"), true);

    assertEquals(users3.size(), 1);
    assertEquals(users3.get(0).getId(), 1234L);

    List<UserV2> users4 = this.service.listUsersByIds(Collections.singletonList(1234L));

    assertEquals(users4.size(), 1);
    assertEquals(users4.get(0).getId(), 1234L);

    List<UserV2> users5 = this.service.listUsersByEmails(Collections.singletonList("tibot@symphony.com"));

    assertEquals(users5.size(), 1);
    assertEquals(users5.get(0).getId(), 1234L);

    List<UserV2> users6 = this.service.listUsersByUsernames(Collections.singletonList("tibot"));

    assertEquals(users6.size(), 1);
    assertEquals(users6.get(0).getId(), 1234L);

    verify(spiedUsersApi).v3UsersGet(isNull(), isNull(), eq("tibot"), eq(true), eq(true), eq("1234"));
    verify(spiedUsersApi).v3UsersGet(eq("1234"), isNull(), isNull(), eq(false), isNull(), eq("1234"));
    verify(spiedUsersApi).v3UsersGet(isNull(), eq("tibot@symphony.com"), isNull(), eq(false), isNull(), eq("1234"));
    verify(spiedUsersApi).v3UsersGet(isNull(), isNull(), eq("tibot"), eq(true), isNull(), eq("1234"));
    verify(spiedSbeUsersApi, never()).lookupUsers(any(), any(), any(), any(), any());
  }

  @Test
  void listUsersByIdsInBatches() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);
    List<Long> uids = LongStream.rangeClosed(1, 250).boxed().collect(Collectors.toList());
    List<Long> uidsWithDuplicates = Stream.concat(uids.stream(), uids.stream()).collect(Collectors.toList());

    List<UserV2> users = this.service.listUsersByIds(uidsWithDuplicates, true);

    assertEquals(3, users.size());
    verify(spiedSbeUsersApi, times(3)).lookupUsers(eq("1234"), any(), isNull(), isNull(), eq(true));
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), eq(toStrings(uids.subList(0, 100))), isNull(), isNull(), eq(true));
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), eq(toStrings(uids.subList(100, 200))), isNull(), isNull(), eq(true));
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), eq(toStrings(uids.subList(200, 250))), isNull(), isNull(), eq(true));
  }

  @Test
  void listUsersByEmailsInBatches() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);
    List<String> emails = IntStream.rangeClosed(1, 101).mapToObj(i -> "user" + i + "@symphony.com")
        .collect(Collectors.toList());

    List<UserV2> users = this.service.listUsersByEmails(emails, null);

    assertEquals(2, users.size());
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), isNull(), eq(emails.subList(0, 100)), isNull(), isNull());
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), isNull(), eq(emails.subList(100, 101)), isNull(), isNull());
  }

  @Test
  void lookupUsersWithEmptyListDoesNotCallApi() throws ApiException {
    assertEquals(Collections.emptyList(), this.service.listUsersByIds(Collections.emptyList(), null));
    assertEquals(Collections.emptyList(), this.service.listUsersByEmails(Collections.emptyList(), null));
    verify(spiedSbeUsersApi, never()).lookupUsers(any(), any(), any(), any(), any());
  }

  @Test
  void lookupUsersWithOnlyNullElementsDoesNotCallApi() throws ApiException {
    assertEquals(Collections.emptyList(), this.service.listUsersByIds(Collections.singletonList(null), null));
    assertEquals(Collections.emptyList(), this.service.listUsersByEmails(Collections.singletonList(null), null));
    verify(spiedSbeUsersApi, never()).lookupUsers(any(), any(), any(), any(), any());
  }

  @Test
  void lookupUsersWithOnlyBlankElementsDoesNotCallApi() throws ApiException {
    assertEquals(Collections.emptyList(), this.service.listUsersByEmails(Arrays.asList("", " "), null));
    verify(spiedSbeUsersApi, never()).lookupUsers(any(), any(), any(), any(), any());
  }

  @Test
  void lookupUsersWithBlankElementsFiltersBlanks() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);

    this.service.listUsersByEmails(Arrays.asList("tibot@symphony.com", " "), null);
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), isNull(), eq(Collections.singletonList("tibot@symphony.com")), isNull(), isNull());
  }

  @Test
  void listUsersByIdsWithOnlyNonPositiveIdsDoesNotCallApi() throws ApiException {
    assertEquals(Collections.emptyList(), this.service.listUsersByIds(Arrays.asList(0L, -1L), null));
    verify(spiedSbeUsersApi, never()).lookupUsers(any(), any(), any(), any(), any());
  }

  @Test
  void listUsersByIdsFiltersNonPositiveIds() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);

    this.service.listUsersByIds(Arrays.asList(0L, 1234L, -1L), null);
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), eq(Collections.singletonList("1234")), isNull(), isNull(), isNull());
  }

  @Test
  void lookupUsersWithSingleRejectedBatchFails() {
    this.mockApiClient.onGet(400, LOOKUP_USERS_V5, "{\"message\": \"All emails are invalid.\"}");

    ApiRuntimeException exception = assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByEmails(Collections.singletonList("not-an-email"), null));

    assertEquals(400, exception.getCode());
  }

  @Test
  void lookupUsersWithAllBatchesRejectedFails() throws ApiException {
    this.mockApiClient.onGet(400, LOOKUP_USERS_V5, "{\"message\": \"All emails are invalid.\"}");
    List<String> emails = IntStream.rangeClosed(1, 101).mapToObj(i -> "not-an-email" + i)
        .collect(Collectors.toList());

    ApiRuntimeException exception = assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByEmails(emails, null));

    assertEquals(400, exception.getCode());
    verify(spiedSbeUsersApi, times(2)).lookupUsers(eq("1234"), isNull(), any(), isNull(), isNull());
  }

  @Test
  void lookupUsersWithMissingSessionTokenFails() throws ApiException {
    when(authSession.getSessionToken()).thenReturn(null);

    ApiRuntimeException exception = assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByEmails(Collections.singletonList("tibot@symphony.com"), null));

    assertEquals(400, exception.getCode());
    verify(spiedSbeUsersApi).lookupUsers(isNull(), isNull(), eq(Collections.singletonList("tibot@symphony.com")),
        isNull(), isNull());
  }

  @Test
  void lookupUsersWithErrorsReturnsFoundUsers() {
    this.mockApiClient.onGet(LOOKUP_USERS_V5, "{\"users\": [{\"id\": 1234, \"username\": \"tibot\"}], "
        + "\"errors\": [{\"error\": \"invalid.format\", \"email\": \"not-an-email\"}]}");

    List<UserV2> users = this.service.listUsersByEmails(Arrays.asList("tibot@symphony.com", "not-an-email"), null);

    assertEquals(1, users.size());
    assertEquals(1234L, users.get(0).getId());
  }

  @Test
  void listUsersByEmailsKeepsOtherBatchesWhenOneIsRejected() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);
    List<String> emails = IntStream.rangeClosed(1, 101).mapToObj(i -> "user" + i + "@symphony.com")
        .collect(Collectors.toList());
    doThrow(new ApiException(400, "All emails are invalid.", Collections.emptyMap(), "All emails are invalid."))
        .when(spiedSbeUsersApi)
        .lookupUsers(eq("1234"), isNull(), eq(emails.subList(0, 100)), isNull(), isNull());

    List<UserV2> users = this.service.listUsersByEmails(emails, null);

    assertEquals(1, users.size());
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), isNull(), eq(emails.subList(100, 101)), isNull(), isNull());
  }

  @Test
  void listUsersByEmailsDeduplicatesIgnoringCase() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);
    List<String> emails = IntStream.rangeClosed(1, 100).mapToObj(i -> "user" + i + "@symphony.com")
        .collect(Collectors.toList());
    List<String> emailsWithDuplicates = new ArrayList<>(emails);
    emailsWithDuplicates.add("USER1@symphony.com");

    this.service.listUsersByEmails(emailsWithDuplicates, null);

    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), isNull(), eq(emails), isNull(), isNull());
  }

  @Test
  void lookupUsersStripsWhitespace() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);

    this.service.listUsersByEmails(Arrays.asList(" tibot@symphony.com ", "tibot@symphony.com"), null);
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), isNull(), eq(Collections.singletonList("tibot@symphony.com")), isNull(), isNull());
  }

  @Test
  void lookupUsersWithNullElementsFiltersNulls() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(LOOKUP_USERS_V5, response);

    List<UserV2> users1 = this.service.listUsersByIds(Arrays.asList(1234L, null), null);
    assertEquals(1, users1.size());
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), eq(Collections.singletonList("1234")), isNull(), isNull(), isNull());

    List<UserV2> users2 = this.service.listUsersByEmails(Arrays.asList("tibot@symphony.com", null), null);
    assertEquals(1, users2.size());
    verify(spiedSbeUsersApi).lookupUsers(eq("1234"), isNull(), eq(Collections.singletonList("tibot@symphony.com")), isNull(), isNull());
  }

  @Test
  void listUsersWithFilterTest() throws ApiException {
    this.mockApiClient.onGet(LIST_USERS_V5, "{\"users\": [{\"userId\": 1234, \"username\": \"tibot\", "
        + "\"active\": true, \"createdDate\": 1700000000000, \"roles\": [\"INDIVIDUAL\"], "
        + "\"displayName\": \"Ti Bot\", \"company\": \"Symphony\", \"accountType\": \"SYSTEM\", "
        + "\"entitlements\": [\"canCreatePublicRoom\"], \"lastLoginDate\": 1700000001000}], "
        + "\"lastUserId\": 1234, \"hasNext\": true}");
    Instant from = Instant.ofEpochMilli(1600000000000L);
    Instant to = Instant.ofEpochMilli(1800000000000L);
    UserListFilter filter = new UserListFilter()
        .userId(1234L)
        .active(true)
        .roles(Arrays.asList(RoleId.INDIVIDUAL, RoleId.USER_PROVISIONING))
        .enabledEntitlements(Arrays.asList(UserFeature.canCreatePublicRoom, UserFeature.sendFilesEnabled))
        .disabledEntitlements(Collections.singletonList(UserFeature.isExternalIMEnabled))
        .createdDateFrom(from)
        .createdDateTo(to);

    V5UserArrayResponse response = this.service.listUsers(filter, 1000L, 10);

    assertEquals(1, response.getUsers().size());
    assertEquals(1234L, response.getUsers().get(0).getUserId());
    assertEquals("tibot", response.getUsers().get(0).getUsername());
    assertEquals(Collections.singletonList("INDIVIDUAL"), response.getUsers().get(0).getRoles());
    assertEquals("Ti Bot", response.getUsers().get(0).getDisplayName());
    assertEquals("Symphony", response.getUsers().get(0).getCompany());
    assertEquals(V5UserResponse.AccountTypeEnum.SYSTEM, response.getUsers().get(0).getAccountType());
    assertEquals(Collections.singletonList("canCreatePublicRoom"), response.getUsers().get(0).getEntitlements());
    assertEquals(1700000001000L, response.getUsers().get(0).getLastLoginDate());
    assertEquals(1234L, response.getLastUserId());
    assertTrue(response.getHasNext());
    verify(spiedSbeUsersApi).listUsers(eq("1234"), eq(10), eq(1000L), eq(Arrays.asList("INDIVIDUAL", "USER_PROVISIONING")),
        eq(1234L), eq(true), eq(1600000000000L), eq(1800000000000L),
        eq(Arrays.asList("canCreatePublicRoom", "sendFilesEnabled")),
        eq(Collections.singletonList("isExternalIMEnabled")));
  }

  @Test
  void listUsersWithRoleAndEntitlementNamesTest() throws ApiException {
    this.mockApiClient.onGet(LIST_USERS_V5, "{\"users\": [], \"hasNext\": false}");
    UserListFilter filter = new UserListFilter()
        .roleNames(Arrays.asList("NEW_ROLE", null))
        .enabledEntitlementNames(Arrays.asList("canUseDialIn", null))
        .disabledEntitlementNames(Arrays.asList(null, "canUseDialOut"));

    this.service.listUsers(filter, null, null);

    verify(spiedSbeUsersApi).listUsers(eq("1234"), isNull(), isNull(), eq(Collections.singletonList("NEW_ROLE")),
        isNull(), isNull(), isNull(), isNull(),
        eq(Collections.singletonList("canUseDialIn")), eq(Collections.singletonList("canUseDialOut")));
  }

  @Test
  void listUsersCapsLimitTest() throws ApiException {
    this.mockApiClient.onGet(LIST_USERS_V5, "{\"users\": [], \"hasNext\": false}");

    this.service.listUsers(null, null, 500);

    verify(spiedSbeUsersApi).listUsers(eq("1234"), eq(100), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
        isNull(), isNull());
  }

  @Test
  void listUsersRejectsNonPositiveLimitTest() throws ApiException {
    assertThrows(IllegalArgumentException.class, () -> this.service.listUsers(null, null, 0));
    assertThrows(IllegalArgumentException.class, () -> this.service.listUsers(null, null, -1));
    verifyListUsersCalls(never());
  }

  @Test
  void listUsersWithoutFilterTest() throws ApiException {
    this.mockApiClient.onGet(LIST_USERS_V5, "{\"users\": [], \"hasNext\": false}");

    V5UserArrayResponse response = this.service.listUsers(null, null, null);

    assertEquals(Collections.emptyList(), response.getUsers());
    verify(spiedSbeUsersApi).listUsers(eq("1234"), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
        isNull(), isNull());
  }

  @Test
  void listUsersTestFailed() {
    this.mockApiClient.onGet(403, LIST_USERS_V5, "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.listUsers(null, null, null));
  }

  @Test
  void listAllUsersPaginationTest() throws ApiException {
    whenListUsers(
        new V5UserArrayResponse().users(Arrays.asList(new V5UserResponse().userId(1L), new V5UserResponse().userId(2L)))
            .lastUserId(2L).hasNext(true),
        new V5UserArrayResponse().users(Collections.singletonList(new V5UserResponse().userId(3L)))
            .lastUserId(3L).hasNext(false));
    UserListFilter filter = new UserListFilter().active(true);

    List<Long> userIds = this.service.listAllUsers(filter, new StreamPaginationAttribute(2, 10))
        .map(V5UserResponse::getUserId)
        .collect(Collectors.toList());

    assertEquals(Arrays.asList(1L, 2L, 3L), userIds);
    verifyListUsersCalls(times(2));
    verify(spiedSbeUsersApi).listUsers(eq("1234"), eq(2), isNull(), isNull(), isNull(), eq(true), isNull(), isNull(),
        isNull(), isNull());
    verify(spiedSbeUsersApi).listUsers(eq("1234"), eq(2), eq(2L), isNull(), isNull(), eq(true), isNull(), isNull(),
        isNull(), isNull());
  }

  @Test
  void listAllUsersStopsAtTotalSizeTest() throws ApiException {
    whenListUsers(
        new V5UserArrayResponse().users(Arrays.asList(new V5UserResponse().userId(1L), new V5UserResponse().userId(2L)))
            .lastUserId(2L).hasNext(true));

    List<V5UserResponse> users = this.service.listAllUsers(null, new StreamPaginationAttribute(2, 2))
        .collect(Collectors.toList());

    assertEquals(2, users.size());
    verifyListUsersCalls(times(1));
  }

  @Test
  void listAllUsersCapsChunkSizeTest() throws ApiException {
    this.mockApiClient.onGet(LIST_USERS_V5, "{\"users\": [{\"userId\": 1234}], \"lastUserId\": 1234, \"hasNext\": false}");

    List<V5UserResponse> users = this.service.listAllUsers(null, new StreamPaginationAttribute(500, 1000))
        .collect(Collectors.toList());

    assertEquals(1, users.size());
    verify(spiedSbeUsersApi).listUsers(eq("1234"), eq(100), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
        isNull(), isNull());
  }

  @Test
  void listAllUsersRejectsNonPositiveChunkSizeTest() throws ApiException {
    assertThrows(IllegalArgumentException.class,
        () -> this.service.listAllUsers(null, new StreamPaginationAttribute(0, 10)));
    verifyListUsersCalls(never());
  }

  @Test
  void listAllUsersDefaultPaginationTest() throws ApiException {
    this.mockApiClient.onGet(LIST_USERS_V5, "{\"users\": [{\"userId\": 1234}], \"hasNext\": false}");

    assertEquals(1, this.service.listAllUsers(null).count());
    verify(spiedSbeUsersApi).listUsers(eq("1234"), eq(100), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
        isNull(), isNull());
  }

  @Test
  void listUsersByIdsWithLocalCallsV3() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(SEARCH_USERS_V3, response);

    List<UserV2> users = this.service.listUsersByIds(Arrays.asList(1234L, 5678L), true, true);

    assertEquals(1, users.size());
    assertEquals("Test Bot", users.get(0).getDisplayName());
    verify(spiedUsersApi).v3UsersGet(eq("1234,5678"), isNull(), isNull(), eq(true), eq(true), eq("1234"));
    verify(spiedSbeUsersApi, never()).lookupUsers(any(), any(), any(), any(), any());
  }

  @Test
  void listUsersByEmailsWithLocalCallsV3() throws IOException, ApiException {
    String response = JsonHelper.readFromClasspath("/user/users.json");
    this.mockApiClient.onGet(SEARCH_USERS_V3, response);

    List<UserV2> users = this.service.listUsersByEmails(Arrays.asList("tibot@symphony.com", "x@x.com"), false, null);

    assertEquals(1, users.size());
    assertEquals("tibot", users.get(0).getUsername());
    verify(spiedUsersApi).v3UsersGet(isNull(), eq("tibot@symphony.com,x@x.com"), isNull(), eq(false), isNull(),
        eq("1234"));
    verify(spiedSbeUsersApi, never()).lookupUsers(any(), any(), any(), any(), any());
  }

  @Test
  void lookupUsersV3NoContent() {
    this.mockApiClient.onGet(SEARCH_USERS_V3, "{}");

    assertEquals(Collections.emptyList(), this.service.listUsersByIds(Collections.singletonList(1234L), true, true));
    assertEquals(Collections.emptyList(),
        this.service.listUsersByEmails(Collections.singletonList("x@x.com"), true, true));
    assertEquals(Collections.emptyList(), this.service.listUsersByIds(Collections.singletonList(1234L)));
    assertEquals(Collections.emptyList(), this.service.listUsersByEmails(Collections.singletonList("x@x.com")));
    assertEquals(Collections.emptyList(),
        this.service.listUsersByUsernames(Collections.singletonList("user-name"), true));
    assertEquals(Collections.emptyList(), this.service.listUsersByUsernames(Collections.singletonList("user-name")));
  }

  @Test
  void lookupUsersV3Failed() {
    this.mockApiClient.onGet(400, SEARCH_USERS_V3, "{}");

    assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByIds(Collections.singletonList(1234L), true, true));
    assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByEmails(Collections.singletonList("tibot@symphony.com"), true, true));
    assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByUsernames(Collections.singletonList("tibot"), true));
    assertThrows(ApiRuntimeException.class, () -> this.service.listUsersByIds(Collections.singletonList(1234L)));
    assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByEmails(Collections.singletonList("tibot@symphony.com")));
    assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByUsernames(Collections.singletonList("tibot")));
  }

  private static List<String> toStrings(List<Long> values) {
    return values.stream().map(String::valueOf).collect(Collectors.toList());
  }

  private void whenListUsers(V5UserArrayResponse page, V5UserArrayResponse... nextPages) throws ApiException {
    doReturn(page, (Object[]) nextPages).when(spiedSbeUsersApi).listUsers(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
  }

  private void verifyListUsersCalls(VerificationMode mode) throws ApiException {
    verify(spiedSbeUsersApi, mode).listUsers(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
  }

  @Test
  void lookupUsersTestFailed() {
    this.mockApiClient.onGet(403, LOOKUP_USERS_V5, "{}");

    assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByIds(Collections.singletonList(1234L), true));
    assertThrows(ApiRuntimeException.class,
        () -> this.service.listUsersByEmails(Collections.singletonList("tibot@symphony.com"), true));
  }

  @Test
  void lookupUsersEmptyBody() {
    this.mockApiClient.onGet(LOOKUP_USERS_V5, "{}");

    assertEquals(Collections.emptyList(), this.service.listUsersByIds(Collections.singletonList(1234L), true));
    assertEquals(Collections.emptyList(), this.service.listUsersByIds(Collections.singletonList(1234L), null));
    assertEquals(Collections.emptyList(), this.service.listUsersByEmails(Collections.singletonList("x@x.com"), true));
    assertEquals(Collections.emptyList(), this.service.listUsersByEmails(Collections.singletonList("x@x.com"), null));
  }

  @Test
  void lookupUsersNoContent() {
    this.mockApiClient.onGet(204, LOOKUP_USERS_V5, "");
    assertEquals(Collections.emptyList(),
        this.service.listUsersByIds(Collections.singletonList(1234L), null));
  }

  @Test
  void searchUserBySearchQueryTest() throws IOException {
    String response = JsonHelper.readFromClasspath("/user/users_by_query.json");
    this.mockApiClient.onPost(SEARCH_USER_BY_QUERY, response);

    UserSearchQuery query = new UserSearchQuery().query("john doe")
        .filters(new UserSearchFilter().title("title").company("Gotham").location("New York"));

    List<UserV2> users = this.service.searchUsers(query, true);

    assertEquals(users.size(), 1);
    assertEquals(users.get(0).getUsername(), "john.doe");
    assertEquals(users.get(0).getDisplayName(), "John Doe");
  }

  @Test
  void searchUserBySearchQuerySkipLimitTest() throws IOException {
    String response = JsonHelper.readFromClasspath("/user/users_by_query.json");
    this.mockApiClient.onPost(SEARCH_USER_BY_QUERY, response);

    UserSearchQuery query = new UserSearchQuery().query("john doe")
        .filters(new UserSearchFilter().title("title").company("Gotham").location("New York"));

    List<UserV2> users = this.service.searchUsers(query, true, new PaginationAttribute(0, 100));

    assertEquals(users.size(), 1);
    assertEquals(users.get(0).getUsername(), "john.doe");
    assertEquals(users.get(0).getDisplayName(), "John Doe");
  }

  @Test
  void searchAllUserBySearchQueryTest() throws IOException {
    String response = JsonHelper.readFromClasspath("/user/users_by_query.json");
    this.mockApiClient.onPost(SEARCH_USER_BY_QUERY, response);

    UserSearchQuery query = new UserSearchQuery().query("john doe")
        .filters(new UserSearchFilter().title("title").company("Gotham").location("New York"));

    List<UserV2> users = this.service.searchAllUsers(query, true).collect(Collectors.toList());

    assertEquals(users.size(), 1);
    assertEquals(users.get(0).getUsername(), "john.doe");
    assertEquals(users.get(0).getDisplayName(), "John Doe");
  }

  @Test
  void searchAllUserBySearchQueryPaginationTest() throws IOException {
    String response = JsonHelper.readFromClasspath("/user/users_by_query.json");
    this.mockApiClient.onPost(SEARCH_USER_BY_QUERY, response);

    UserSearchQuery query = new UserSearchQuery().query("john doe")
        .filters(new UserSearchFilter().title("title").company("Gotham").location("New York"));

    List<UserV2> users = this.service.searchAllUsers(query, true, new StreamPaginationAttribute(100, 100))
        .collect(Collectors.toList());

    assertEquals(users.size(), 1);
    assertEquals(users.get(0).getUsername(), "john.doe");
    assertEquals(users.get(0).getDisplayName(), "John Doe");
  }

  @Test
  void followUserTest() throws ApiException {
    this.mockApiClient.onPost(V1_USER_FOLLOW.replace("{uid}", "1234"), "{}");

    this.service.followUser(Arrays.asList(12345L, 12346L), 1234L);

    verify(this.spiedUserApi).v1UserUidFollowPost(eq("1234"), eq(1234L),
        eq(new FollowersList().followers(Arrays.asList(12345L, 12346L))));
  }

  @Test
  void followUserFailed() {
    this.mockApiClient.onPost(400, V1_USER_FOLLOW.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.followUser(Collections.singletonList(12345L), 1234L));
  }

  @Test
  void unfollowUserTest() throws ApiException {
    this.mockApiClient.onPost(V1_USER_UNFOLLOW.replace("{uid}", "1234"), "{}");

    this.service.unfollowUser(Arrays.asList(12345L, 12346L), 1234L);

    verify(this.spiedUserApi).v1UserUidUnfollowPost(eq("1234"), eq(1234L),
        eq(new FollowersList().followers(Arrays.asList(12345L, 12346L))));
  }

  @Test
  void unfollowFailed() {
    this.mockApiClient.onPost(400, V1_USER_UNFOLLOW.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class, () -> this.service.unfollowUser(Collections.singletonList(12345L), 1234L));
  }

  @Test
  void listUserFollowersTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWERS.replace("{uid}", "1234"),
        "{\n"
            + "    \"count\": 3,\n"
            + "    \"followers\": [\n"
            + "        13056700579848,\n"
            + "        13056700580889,\n"
            + "        13056700580890\n"
            + "    ],\n"
            + "    \"pagination\": {\n"
            + "        \"cursors\": {\n"
            + "            \"before\": \"1\",\n"
            + "            \"after\": \"4\"\n"
            + "        }\n"
            + "    }\n"
            + "}");

    FollowersListResponse response = this.service.listUserFollowers(1234L);

    assertEquals(response.getCount(), 3);
    assertEquals(response.getFollowers().get(0), 13056700579848L);
    assertEquals(response.getFollowers().get(1), 13056700580889L);
    assertEquals(response.getFollowers().get(2), 13056700580890L);
  }

  @Test
  void listUserFollowersPaginationTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWERS.replace("{uid}", "1234"),
        "{\n"
            + "    \"count\": 3,\n"
            + "    \"followers\": [\n"
            + "        13056700579848,\n"
            + "        13056700580889,\n"
            + "        13056700580890\n"
            + "    ],\n"
            + "    \"pagination\": {\n"
            + "        \"cursors\": {\n"
            + "            \"before\": \"1\",\n"
            + "            \"after\": \"4\"\n"
            + "        }\n"
            + "    }\n"
            + "}");

    FollowersListResponse response = this.service.listUserFollowers(1234L, new CursorPaginationAttribute(4, 1, 5));

    assertEquals(response.getCount(), 3);
    assertEquals(response.getFollowers().get(0), 13056700579848L);
    assertEquals(response.getFollowers().get(1), 13056700580889L);
    assertEquals(response.getFollowers().get(2), 13056700580890L);
  }

  @Test
  void listAllUserFollowersTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWERS.replace("{uid}", "1234"), "{\n"
        + "    \"count\": 3,\n"
        + "    \"followers\": [\n"
        + "        13056700579848,\n"
        + "        13056700580889,\n"
        + "        13056700580890\n"
        + "    ],\n"
        + "    \"pagination\": {\n"
        + "        \"cursors\": {\n"
        + "            \"before\": \"1\"\n"
        + "        }\n"
        + "    }\n"
        + "}");

    List<Long> followers = this.service.listAllUserFollowers(1234L).collect(Collectors.toList());

    assertEquals(followers.size(), 3);
    assertEquals(followers.get(0), 13056700579848L);
    assertEquals(followers.get(1), 13056700580889L);
    assertEquals(followers.get(2), 13056700580890L);
  }

  @Test
  void listAllUserFollowersNoPaginationTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWERS.replace("{uid}", "1234"), "{\n"
        + "    \"count\": 3,\n"
        + "    \"followers\": [\n"
        + "        13056700579848,\n"
        + "        13056700580889,\n"
        + "        13056700580890\n"
        + "    ]\n"
        + "}");

    List<Long> followers = this.service.listAllUserFollowers(1234L).collect(Collectors.toList());

    assertEquals(followers.size(), 3);
    assertEquals(followers.get(0), 13056700579848L);
    assertEquals(followers.get(1), 13056700580889L);
    assertEquals(followers.get(2), 13056700580890L);
  }

  @Test
  void listAllUserFollowersPaginationTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWERS.replace("{uid}", "1234"), "{\n"
        + "    \"count\": 3,\n"
        + "    \"followers\": [\n"
        + "        13056700579848,\n"
        + "        13056700580889,\n"
        + "        13056700580890\n"
        + "    ],\n"
        + "    \"pagination\": {\n"
        + "        \"cursors\": {\n"
        + "            \"before\": \"1\"\n"
        + "        }\n"
        + "    }\n"
        + "}");

    List<Long> followers = this.service.listAllUserFollowers(1234L, new StreamPaginationAttribute(10, 10)).collect(Collectors.toList());

    assertEquals(followers.size(), 3);
    assertEquals(followers.get(0), 13056700579848L);
    assertEquals(followers.get(1), 13056700580889L);
    assertEquals(followers.get(2), 13056700580890L);
  }

  @Test
  void listUserFollowingTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWING.replace("{uid}", "1234"),
        "{\n"
            + "    \"count\": 2,\n"
            + "    \"following\": [\n"
            + "        13056700580888,\n"
            + "        13056700580889\n"
            + "    ],\n"
            + "    \"pagination\": {\n"
            + "        \"cursors\": {\n"
            + "            \"before\": \"1\"\n"
            + "        }\n"
            + "    }\n"
            + "}");

    FollowingListResponse response = this.service.listUsersFollowing(1234L);

    assertEquals(response.getCount(), 2);
    assertEquals(response.getFollowing().get(0), 13056700580888L);
    assertEquals(response.getFollowing().get(1), 13056700580889L);
  }

  @Test
  void listUserFollowingPaginationTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWING.replace("{uid}", "1234"),
        "{\n"
            + "    \"count\": 2,\n"
            + "    \"following\": [\n"
            + "        13056700580888,\n"
            + "        13056700580889\n"
            + "    ],\n"
            + "    \"pagination\": {\n"
            + "        \"cursors\": {\n"
            + "            \"before\": \"1\"\n"
            + "        }\n"
            + "    }\n"
            + "}");

    FollowingListResponse response = this.service.listUsersFollowing(1234L, new CursorPaginationAttribute(4, 1, 5));

    assertEquals(response.getCount(), 2);
    assertEquals(response.getFollowing().get(0), 13056700580888L);
    assertEquals(response.getFollowing().get(1), 13056700580889L);
  }

  @Test
  void listAllUserFollowingTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWING.replace("{uid}", "1234"),
        "{\n"
            + "    \"count\": 2,\n"
            + "    \"following\": [\n"
            + "        13056700580888,\n"
            + "        13056700580889\n"
            + "    ],\n"
            + "    \"pagination\": {\n"
            + "        \"cursors\": {\n"
            + "            \"before\": \"1\"\n"
            + "        }\n"
            + "    }\n"
            + "}");

    List<Long> followers = this.service.listAllUserFollowing(1234L).collect(Collectors.toList());

    assertEquals(followers.size(), 2);
    assertEquals(followers.get(0), 13056700580888L);
    assertEquals(followers.get(1), 13056700580889L);
  }

  @Test
  void listAllUserFollowingsPaginationTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWING.replace("{uid}", "1234"),
        "{\n"
            + "    \"count\": 2,\n"
            + "    \"following\": [\n"
            + "        13056700580888,\n"
            + "        13056700580889\n"
            + "    ],\n"
            + "    \"pagination\": {\n"
            + "        \"cursors\": {\n"
            + "            \"before\": \"1\"\n"
            + "        }\n"
            + "    }\n"
            + "}");

    List<Long> followers = this.service.listAllUserFollowing(1234L, new StreamPaginationAttribute(10, 10)).collect(Collectors.toList());

    assertEquals(followers.size(), 2);
    assertEquals(followers.get(0), 13056700580888L);
    assertEquals(followers.get(1), 13056700580889L);
  }

  @Test
  void listAllUserFollowingsPaginationNoPaginationTest() {
    this.mockApiClient.onGet(V1_LIST_FOLLOWING.replace("{uid}", "1234"),
        "{\n"
            + "    \"count\": 2,\n"
            + "    \"following\": [\n"
            + "        13056700580888,\n"
            + "        13056700580889\n"
            + "    ]\n"
            + "}");

    List<Long> followers = this.service.listAllUserFollowing(1234L, new StreamPaginationAttribute(10, 10)).collect(Collectors.toList());

    assertEquals(followers.size(), 2);
    assertEquals(followers.get(0), 13056700580888L);
    assertEquals(followers.get(1), 13056700580889L);
  }

  @Test
  void userDetailMapperNullTest() {
    V2UserDetail userDetailNull = UserDetailMapper.INSTANCE.userDetailToV2UserDetail(null);

    assertNull(userDetailNull);

    V2UserDetail userDetail = UserDetailMapper.INSTANCE.userDetailToV2UserDetail(new UserDetail());

    assertNull(userDetail.getUserAttributes());

    V2UserDetail userDetail1 = UserDetailMapper.INSTANCE.userDetailToV2UserDetail(
        new UserDetail().userAttributes(new UserAttributes().accountType(null)));
    assertNull(userDetail1.getUserAttributes().getAccountType());
  }

  @Test
  void createUser() throws IOException {
    String responseV2 = JsonHelper.readFromClasspath("/user/user_detail.json");
    this.mockApiClient.onPost(V2_USER_CREATE, responseV2);
    V2UserDetail userDetails = this.service.create(new V2UserCreate());

    assertEquals(userDetails.getUserAttributes().getUserName(), "johndoe");
  }

  @Test
  void createUserMissingPayload() {
    Exception exception = assertThrows(ApiRuntimeException.class, () -> this.service.create(null));
    assertTrue(exception.getMessage().contains(
        String.format(MISSING_REQUIRED_PARAMETER_EXCEPTION_MESSAGE, "payload", "v2AdminUserCreatePost")));
  }

  @Test
  void updateUser() throws IOException {
    String responseV2 = JsonHelper.readFromClasspath("/user/user_detail.json");
    responseV2 = responseV2.replace("\"userName\": \"johndoe\"", "\"userName\": \"johndoe-UPDATED\"");
    Long userId = 7215545078461L;

    this.mockApiClient.onPost(V2_USER_UPDATE.replace("{uid}", userId+""), responseV2);
    V2UserDetail userDetails = this.service.update(userId, new V2UserAttributes());

    assertEquals(userDetails.getUserAttributes().getUserName(), "johndoe-UPDATED");
  }

  @Test
  void updateUserMissingPayload() {
    this.mockApiClient.onPost(V2_USER_UPDATE.replace("{uid}", "123L"), "resContent");
    Exception exception = assertThrows(ApiRuntimeException.class, () -> this.service.update(123L, null));

    assertTrue(exception.getMessage().contains(
        String.format(MISSING_REQUIRED_PARAMETER_EXCEPTION_MESSAGE, "payload", "v2AdminUserUidUpdatePost")));
  }

  @Test
  void updateUserMissingUserId() {
    this.mockApiClient.onPost(V2_USER_UPDATE.replace("{uid}", "123L"), "resContent");
    Exception exception = assertThrows(ApiRuntimeException.class, () -> this.service.update(null, new V2UserAttributes()));

    assertTrue(exception.getMessage().contains(
        String.format(MISSING_REQUIRED_PARAMETER_EXCEPTION_MESSAGE, "uid", "v2AdminUserUidUpdatePost")));
  }

  @Test
  void listAuditTrail() throws IOException {
    String response = JsonHelper.readFromClasspath("/audit_trail/audit_trail_initiator_list_v1.json");
    this.mockApiClient.onGet(V1_AUDIT_TRAIL_PRIVILEGED_USER, response);

    V1AuditTrailInitiatorList v1AuditTrailInitiatorList = this.service.listAuditTrail(1551888601279L, 1551888601279L,
        new CursorPaginationAttribute(1,3,2),1353716993L, "SUPER_ADMINISTRATOR");

    assertEquals(v1AuditTrailInitiatorList.getItems().size(), 2);
    assertEquals(v1AuditTrailInitiatorList.getPagination(), null);
  }

  @Test
  void listAllAuditTrailNoPagination() throws IOException {
    String response = JsonHelper.readFromClasspath("/audit_trail/audit_trail_initiator_list_v1.json");
    this.mockApiClient.onGet(V1_AUDIT_TRAIL_PRIVILEGED_USER, response);

    final List<V1AuditTrailInitiatorResponse> auditTrails =
        this.service.listAllAuditTrail(1551888601279L, 1551888601279L, 1353716993L, "SUPER_ADMINISTRATOR", 2, 3)
            .collect(Collectors.toList());

    assertEquals(auditTrails.size(), 2);
  }

  @Test
  void listAllAuditTrail() throws IOException {
    String response = JsonHelper.readFromClasspath("/audit_trail/audit_trail_initiator_list_v1_pagination.json");
    this.mockApiClient.onGet(V1_AUDIT_TRAIL_PRIVILEGED_USER, response);

    final List<V1AuditTrailInitiatorResponse> auditTrails =
        this.service.listAllAuditTrail(1551888601279L, 1551888601279L, 1353716993L, "SUPER_ADMINISTRATOR", 2, 3)
            .collect(Collectors.toList());

    assertEquals(auditTrails.size(), 2);
  }

  @Test
  void listAuditTrailOnlyRequiredParams() throws IOException {
    String response = JsonHelper.readFromClasspath("/audit_trail/audit_trail_initiator_list_v1.json");
    this.mockApiClient.onGet(V1_AUDIT_TRAIL_PRIVILEGED_USER, response);

    V1AuditTrailInitiatorList v1AuditTrailInitiatorList = this.service.listAuditTrail(1551888601279L, null,
        null, null, null);

    assertEquals(v1AuditTrailInitiatorList.getItems().size(), 2);
    assertEquals(v1AuditTrailInitiatorList.getPagination(), null);
  }

  @Test
  void listAuditTrailRequiredParamsMissing() throws IOException {
    this.mockApiClient.onGet(V1_AUDIT_TRAIL_PRIVILEGED_USER, "resContent");
    Exception exception = assertThrows(ApiRuntimeException.class, () -> this.service.listAuditTrail(null, 1551888601279L,
        new CursorPaginationAttribute(1,3,2),1353716993L, "SUPER_ADMINISTRATOR"));

    assertTrue(exception.getMessage().contains(
        String.format(MISSING_REQUIRED_PARAMETER_EXCEPTION_MESSAGE, "startTimestamp", "v1AudittrailPrivilegeduserGet")));
  }

  @Test
  void suspendUserTestSuccess() throws ApiException {
    this.mockApiClient.onPut(SUSPEND_USER.replace("{uid}", "1234"), "{}");

    UserSuspension userSuspension = new UserSuspension();
    userSuspension.setSuspended(true);
    userSuspension.setSuspensionReason("reason why");
    Instant now = Instant.now();
    userSuspension.setSuspendedUntil(now.toEpochMilli());

    this.service.suspendUser(1234L, "reason why", now);

    verify(spiedUserApi).v1AdminUserUserIdSuspensionUpdatePut(
        eq("1234"),
        eq(1234L),
        eq(userSuspension));
  }

  @Test
  void suspendUserTestFailed() {
    this.mockApiClient.onPut(400, SUSPEND_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class,
        () -> this.service.suspendUser(1234L, "reason", Instant.now().plus(Duration.ofDays(1))));
  }

  @Test
  void unsuspendUserTestSuccess() throws ApiException {
    this.mockApiClient.onPut(SUSPEND_USER.replace("{uid}", "1234"), "{}");

    UserSuspension userSuspension = new UserSuspension();
    userSuspension.setSuspended(false);

    this.service.unsuspendUser(1234L);

    verify(spiedUserApi).v1AdminUserUserIdSuspensionUpdatePut(
        eq("1234"),
        eq(1234L),
        eq(userSuspension));
  }

  @Test
  void unsuspendUserTestFailed() {
    this.mockApiClient.onPut(400, SUSPEND_USER.replace("{uid}", "1234"), "{}");

    assertThrows(ApiRuntimeException.class,
        () -> this.service.unsuspendUser(1234L));
  }
}
