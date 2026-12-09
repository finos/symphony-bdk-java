## 1. OpenAPI Specification & Code Generation

- [x] 1.1 Point the `Users` spec override in `symphony-bdk-core/build.gradle` at the `BE-10554_Add_Companies_API` branch adding `GET /v5/companies`
- [x] 1.2 Generate OpenAPI client and models: `CompaniesApi`, `V5Company`, `V5CompanyList`

## 2. Core Service Implementation

- [x] 2.1 Create `com.symphony.bdk.core.service.company.OboCompanyService` interface declaring `searchCompanies(List<String>, List<Integer>)`
- [x] 2.2 Create `com.symphony.bdk.core.service.company.CompanyService` implementing `OboCompanyService` and `OboService<OboCompanyService>` with `RetryWithRecoveryBuilder`
- [x] 2.3 Add `getCompanyService()` factory method to `ServiceFactory`
- [x] 2.4 Add `companies()` and `getCompanyService()` accessors to `SymphonyBdk`
- [x] 2.5 Add `companies()` and `getCompanyService()` accessors to `OboServices`
- [x] 2.6 Add `package-info.java` annotated with `@NullMarked`

## 3. Spring Boot Auto-Configuration

- [x] 3.1 Register `@Bean companyService` in `BdkServiceConfig`
- [x] 3.2 Register `@Bean oboCompanyService` in `BdkOboServiceConfig`

## 4. Testing & Verification

- [x] 4.1 Unit tests in `CompanyServiceTest` covering successful lookup, empty response, OBO mode, and unauthenticated errors
- [x] 4.2 Update `ServiceFactoryTest` and `OboServicesTest`
- [x] 4.3 Run Gradle build and tests
