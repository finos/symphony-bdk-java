## Context

The `GET /v5/companies` endpoint looks up companies by name and/or company id, returning a `V5CompanyList` of `V5Company` entries (name, company id, aliases). Name matching is partial and case-insensitive; matching on company id is exact.

This design introduces a first-class `CompanyService` and its OBO counterpart `OboCompanyService` in `symphony-bdk-core`, wired into `ServiceFactory`, `SymphonyBdk`, `OboServices`, and Spring Boot auto-configurations.

## Goals / Non-Goals

**Goals:**
- Provide a first-class service for looking up companies by name and/or company id.
- Support both bot service account sessions and On-Behalf-Of (OBO) user sessions.
- Provide automatic retry with recovery on 401 unauthorized (token refresh) via `RetryWithRecoveryBuilder`.
- Provide Spring Boot starter auto-configurations for bot and OBO modes.

**Non-Goals:**
- Creating, updating, or deleting companies (the endpoint is read-only).
- Resolving companies to streams/rooms (performed by the caller using the returned company id).

## Decisions

**D1 — Package Structure.** The service is placed in its own dedicated package, `com.symphony.bdk.core.service.company`, alongside other functional service packages (`clientdata`, `user`, `message`, etc.). It includes `package-info.java` annotated with `@NullMarked`.

**D2 — Service Interface and Ergonomics.** Following BDK conventions (e.g., `ClientDataService` and `OboClientDataService`), `CompanyService` implements `OboCompanyService` and `OboService<OboCompanyService>`. The single `searchCompanies(names, companyIds)` method unwraps the generated `V5CompanyList` and returns `List<V5Company>` directly (empty when none match), as the wrapper carries no pagination or additional fields.

**D3 — OBO Support.** Calling `.obo(AuthSession)` on `CompanyService` creates a new instance scoped to the user session, while maintaining the same retry policies. `OboServices.companies()` provides entry-point access.

**D4 — Null company id list.** The generated `CompaniesApi.getCompanies` maps the company id list through a `stream()` call, so a `null` list throws a `NullPointerException`; `names` is passed straight through and tolerates `null`. `CompanyService` therefore substitutes an empty list for a `null` company id argument (an empty list means "no company-id filter"), allowing name-only lookups.
