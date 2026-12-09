package com.symphony.bdk.core.service.company;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.retry.RetryWithRecoveryBuilder;
import com.symphony.bdk.core.test.MockApiClient;
import com.symphony.bdk.gen.api.model.V5Company;
import com.symphony.bdk.http.api.ApiClient;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

class CompanyServiceTest {

  private static final String SESSION_TOKEN = "test-session-token";
  private static final String COMPANIES_PATH = "/v5/companies";

  private static final String COMPANIES_JSON = "{\n"
      + "  \"companies\": [\n"
      + "    {\"name\": \"HSBC\", \"companyId\": 1234, \"aliases\": [\"HSBC Bank\"]}\n"
      + "  ]\n"
      + "}";

  private MockApiClient mockApiClient;
  private AuthSession authSession;
  private CompanyService service;

  @BeforeEach
  void setUp() {
    this.mockApiClient = new MockApiClient();
    this.authSession = mock(AuthSession.class);
    when(this.authSession.getSessionToken()).thenReturn(SESSION_TOKEN);

    ApiClient usersClient = this.mockApiClient.getApiClient("");
    this.service = new CompanyService(usersClient, this.authSession, new RetryWithRecoveryBuilder<>());
  }

  @Test
  void testSearchCompaniesSuccess() {
    this.mockApiClient.onGet(COMPANIES_PATH, COMPANIES_JSON);

    List<V5Company> companies = this.service.searchCompanies(List.of("HSBC"), null);
    assertEquals(1, companies.size());
    assertEquals("HSBC", companies.get(0).getName());
    assertEquals(1234, companies.get(0).getCompanyId());
    assertEquals(List.of("HSBC Bank"), companies.get(0).getAliases());
  }

  @Test
  void testEmptyResponseReturnsEmptyList() {
    this.mockApiClient.onGet(COMPANIES_PATH, "{}");

    List<V5Company> companies = this.service.searchCompanies(null, List.of(1234));
    assertNotNull(companies);
    assertTrue(companies.isEmpty());
  }

  @Test
  void testOboModeExecution() {
    AuthSession oboSession = mock(AuthSession.class);
    when(oboSession.getSessionToken()).thenReturn("obo-token");

    OboCompanyService oboService = this.service.obo(oboSession);
    assertNotNull(oboService);

    this.mockApiClient.onGet(COMPANIES_PATH, COMPANIES_JSON);
    List<V5Company> companies = oboService.searchCompanies(List.of("HSBC"), null);
    assertEquals(1, companies.size());
    assertEquals("HSBC", companies.get(0).getName());
  }

  @Test
  void testMissingAuthSessionThrowsIllegalStateException() {
    ApiClient usersClient = this.mockApiClient.getApiClient("");
    CompanyService unauthenticatedService =
        new CompanyService(usersClient, new RetryWithRecoveryBuilder<>());

    assertThrows(IllegalStateException.class, () -> unauthenticatedService.searchCompanies(List.of("HSBC"), null));
  }
}
