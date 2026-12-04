# SecureScan AI frontend integration report

## Architecture found
- Frontend: React 19-compatible JSX application, Vite, React Router, lucide-react, Recharts dependency, CSS. The supplied source had a single App.jsx, one API placeholder, mock data, and a single stylesheet.
- Backend: Java Spring Boot, Spring Security stateless JWT, Spring Data JPA, PostgreSQL, GitHub App API integration, GitHub Actions Semgrep workflow, Groq-powered finding explanation.

## Existing backend API contracts inspected
- `POST /api/v1/users` — signup body `{name,email,password}`; returns user `{id,name,email}` with 201.
- `POST /api/v1/auth/login` — login body `{email,password}`; returns JWT as raw response text.
- `POST /api/v1/repositories` — body `{url}`; authenticated; returns `{id,name,url,owner,createdAt}`.
- `POST /api/v1/scans` — body `{repositoryId}`; authenticated; returns `{id,status,createdAt,startedAt,completedAt,repositoryId,repositoryName}`.
- `GET /api/v1/scans/{scanId}` — authenticated scan status.
- `GET /api/v1/scans/history/{repositoryId}` — authenticated repository scan history.
- `GET /api/v1/scans/{scanId}/findings` — authenticated findings with `ruleId`, `message`, `filePath`, line range, severity, category, CWE, and `aiExplanation`.
- `GET /api/v1/scans/{scanId}/process` — manual processing endpoint, not normally needed because scan status polling triggers processing in the service.
- `GET /api/v1/gemini/test` and `/api/v1/github/**` are diagnostic/test endpoints; they are not exposed as user-facing frontend features.

## Frontend work completed in this delivery
- Replaced the placeholder API layer with centralized fetch handling, configurable API base URL, JWT Authorization header, raw-text JWT handling, JSON parsing, and readable API errors.
- Connected signup, login, logout, repository creation, scan creation, scan status polling, repository scan history, and finding retrieval.
- Removed mock data imports and mock scan completion/findings from the user workflow.
- Dashboard metrics now derive from loaded repositories, scans, and findings (no hard-coded metric counts).
- Repository search and scan-history filtering are functional client-side.
- Scan findings display backend message, rule, severity, file, line range, CWE, and stored AI explanation.
- CSV export is implemented for scan history and findings.
- Added session notifications and browser-local preferences.
- Kept the supplied dark UI design and extended mobile table/form behavior.

## Backend changes required
See `BACKEND_CHANGES_REQUIRED.md`. Confirmed missing APIs: `GET /api/v1/repositories`, `GET /api/v1/users/me`, `PUT /api/v1/users/me`, and `PUT /api/v1/users/me/password`. The Settings forms call the latter two; they will show backend errors until those endpoints are added. Repository list loading also requires the GET endpoint.

## Not supported by the supplied backend
- Repository deletion (no DELETE endpoint), therefore no fake delete button is presented.
- Server-persisted notifications or workspace preferences. Notifications/preferences in this frontend are browser-local.
- Roles/role-based access and paginated list endpoints.

## Verification limitations
- Source and controller/DTO contracts were inspected directly.
- A local frontend production build could not be completed in this environment because `npm install` timed out while resolving/downloading dependencies. No claim is made that a build or live end-to-end backend test passed.
- The full runtime workflow still depends on the user's PostgreSQL database, environment secrets, GitHub App installation permissions, target repository access, and GitHub Actions execution.
