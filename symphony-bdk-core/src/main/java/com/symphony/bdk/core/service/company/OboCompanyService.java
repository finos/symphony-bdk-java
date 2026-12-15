package com.symphony.bdk.core.service.company;

import com.symphony.bdk.gen.api.model.V5Company;

import org.apiguardian.api.API;

import java.util.List;

/**
 * Service interface exposing OBO-enabled endpoints to look up companies.
 */
@API(status = API.Status.STABLE)
public interface OboCompanyService {

  /**
   * Look up companies by name and/or company id. At least one of the two must be provided; both
   * may be combined. Name matching is partial and case-insensitive.
   * {@link CompanyService#searchCompanies(List, List)}
   *
   * @param names company names to look up, may be {@code null}.
   * @param companyIds company ids to look up, may be {@code null}.
   * @return the matching companies, empty when none match.
   */
  List<V5Company> searchCompanies(List<String> names, List<Integer> companyIds);
}
