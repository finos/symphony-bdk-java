# company-service Specification

## Purpose
Provides company lookup by name and/or company id for authenticated bot and On-Behalf-Of (OBO) user sessions via the `GET /v5/companies` Symphony endpoint.

## Requirements

### Requirement: Company Lookup
`CompanyService` and `OboCompanyService` SHALL look up companies from the `GET /v5/companies` endpoint by name and/or company id, returning the list of matching `V5Company` elements. At least one of `name` or `companyId` is provided; both may be combined. Name matching is partial and case-insensitive.

#### Scenario: Successful company lookup
- **WHEN** `searchCompanies(names, companyIds)` is called with an active bot or OBO session and at least one criterion
- **THEN** the companies endpoint is queried and the list of matching `V5Company` elements is returned

#### Scenario: No match
- **WHEN** the lookup matches no company
- **THEN** an empty list is returned

#### Scenario: Unauthenticated invocation
- **WHEN** `searchCompanies(...)` is called on an unauthenticated service instance without an active `AuthSession`
- **THEN** an `IllegalStateException` is thrown before any network call is initiated

### Requirement: OBO Session Support
`CompanyService` SHALL implement `OboService<OboCompanyService>` such that calling `.obo(AuthSession)` produces an instance scoped to the specified user session, using the user session token for authentication.

#### Scenario: OBO execution
- **WHEN** `.obo(oboSession)` is invoked with an OBO auth session
- **THEN** subsequent calls execute against `/v5/companies` using the OBO session token

### Requirement: BDK Entry Point Availability
`SymphonyBdk` and `OboServices` SHALL expose `companies()` and `getCompanyService()` accessors returning `CompanyService` and `OboCompanyService` respectively. `ServiceFactory` SHALL provide `getCompanyService()`.

#### Scenario: Entry point retrieval
- **WHEN** `bdk.companies()` or `oboServices.companies()` is invoked
- **THEN** a fully initialized company service is returned
