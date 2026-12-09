package com.symphony.bdk.core.service.company;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.retry.RetryWithRecovery;
import com.symphony.bdk.core.retry.RetryWithRecoveryBuilder;
import com.symphony.bdk.core.retry.function.SupplierWithApiException;
import com.symphony.bdk.core.service.OboService;
import com.symphony.bdk.gen.api.CompaniesApi;
import com.symphony.bdk.gen.api.model.V5Company;
import com.symphony.bdk.gen.api.model.V5CompanyList;
import com.symphony.bdk.http.api.ApiClient;
import com.symphony.bdk.http.api.ApiException;

import org.apiguardian.api.API;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Service to look up companies by name or company id from the {@code GET /v5/companies} endpoint.
 */
@API(status = API.Status.STABLE)
public class CompanyService implements OboCompanyService, OboService<OboCompanyService> {

  private final ApiClient apiClient;
  private final CompaniesApi companiesApi;
  private final @Nullable AuthSession authSession;
  private final RetryWithRecoveryBuilder<?> retryBuilder;

  public CompanyService(ApiClient apiClient, AuthSession authSession,
      RetryWithRecoveryBuilder<?> retryBuilder) {
    this.apiClient = apiClient;
    this.companiesApi = new CompaniesApi(apiClient);
    this.authSession = authSession;
    this.retryBuilder = RetryWithRecoveryBuilder.copyWithoutRecoveryStrategies(retryBuilder)
        .recoveryStrategy(ApiException::isUnauthorized, authSession::refresh);
  }

  public CompanyService(ApiClient apiClient, RetryWithRecoveryBuilder<?> retryBuilder) {
    this.apiClient = apiClient;
    this.companiesApi = new CompaniesApi(apiClient);
    this.authSession = null;
    this.retryBuilder = RetryWithRecoveryBuilder.copyWithoutRecoveryStrategies(retryBuilder);
  }

  @Override
  public OboCompanyService obo(AuthSession oboSession) {
    return new CompanyService(this.apiClient, oboSession, this.retryBuilder);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V5Company> searchCompanies(List<String> names, List<Integer> companyIds) {
    V5CompanyList response = executeAndRetry("searchCompanies",
        () -> this.companiesApi.getCompanies(this.authSession.getSessionToken(), names, companyIds));
    return response.getCompanies() == null ? Collections.emptyList() : response.getCompanies();
  }

  private <T> T executeAndRetry(String name, SupplierWithApiException<T> supplier) {
    checkAuthSession(this.authSession);
    return RetryWithRecovery.executeAndRetry(this.retryBuilder, name, this.apiClient.getBasePath(), supplier);
  }
}
