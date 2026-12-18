## Why

The Symphony MCP server is adding a `get_company` tool so a user can resolve a company (for example "JPM" or "HSBC") to its company id, then use that id to filter their streams, rooms, and AI context ("retrieve all the rooms where I talk to JPM"). The MCP server calls the BDK, which in turn calls SBE Users.

With the addition of the `GET /v5/companies` endpoint in SBE Users and its formal specification in `symphony-api-spec`, BDK Java needs a first-class service to expose company lookup cleanly to bots and OBO user sessions.

## What Changes

- **New package `com.symphony.bdk.core.service.company`** containing:
  - `CompanyService`: Service implementing `OboCompanyService` and `OboService<OboCompanyService>` with automatic retry and 401 session token recovery.
  - `OboCompanyService`: Service interface exposing OBO-enabled company lookup.
  - `package-info.java`: Annotated with `@NullMarked`.
- **Company Lookup Method**:
  - `searchCompanies(List<String> names, List<Integer> companyIds)`: Looks up companies by name and/or company id, returning the list of matching `V5Company`. Name matching is partial and case-insensitive; a `null` company id list is sent to Directory as an empty list.
- **BDK Entry Point Access**:
  - `SymphonyBdk.companies()` and `SymphonyBdk.getCompanyService()` accessors.
  - `OboServices.companies()` and `OboServices.getCompanyService()` accessors.
  - `ServiceFactory.getCompanyService()` factory method.
- **Spring Boot Starter Configuration**:
  - `@Bean companyService(...)` auto-configured in `BdkServiceConfig`.
  - `@Bean oboCompanyService(...)` auto-configured in `BdkOboServiceConfig`.
- **OpenAPI Specification**:
  - Pointed the `Users` spec override in `symphony-bdk-core/build.gradle` at the `BE-10554_Add_Companies_API` branch, which adds the `GET /v5/companies` path (tag `Companies`) and the `V5Company` / `V5CompanyList` schemas. This generates `CompaniesApi`, `V5Company`, and `V5CompanyList`. The override is temporary until the endpoint merges into the upstream FINOS `symphony-api-spec`, after which `Users` reverts to the pinned `apiBaseUrl`.
- **Testing**:
  - Unit test coverage in `CompanyServiceTest` covering successful lookup, empty response, OBO execution, and unauthorized state exceptions.
  - Updated `ServiceFactoryTest` and `OboServicesTest`.

## Capabilities

### New Capabilities
- `company-service`: Company lookup by name or company id via bot and OBO sessions.

### Modified Capabilities
*(none)*

## Impact

**Code**:
- New service package `com.symphony.bdk.core.service.company`
- `SymphonyBdk.java`, `OboServices.java`, `ServiceFactory.java`: added company accessors
- `BdkServiceConfig.java`, `BdkOboServiceConfig.java`: Spring starter bean configurations
- `symphony-bdk-core/build.gradle`: pointed the `Users` spec override at `BE-10554_Add_Companies_API`

**Dependencies**:
- No new external runtime dependencies.

**Docs**:
- Added capability specs.
