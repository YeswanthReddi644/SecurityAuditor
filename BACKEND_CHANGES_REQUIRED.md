# Manual backend changes required for full feature parity

I did not modify the backend ZIP. The following gaps were verified in the supplied Spring Boot source. Existing API contracts are retained.

## 1. Add repository listing (required for the Repositories and Dashboard pages)

**Files:**
- `src/main/java/com/securityauditor/repository/repository/GitRepositoryRepository.java`
- `src/main/java/com/securityauditor/repository/service/RepositoryService.java`
- `src/main/java/com/securityauditor/controller/RepositoryController.java`

In `GitRepositoryRepository`, add:

```java
List<GitRepository> findAllByUser_EmailOrderByCreatedAtDesc(String email);
```

Add `import java.util.List;`.

In `RepositoryService`, add this method:

```java
public List<GitRepositoryResponse> getRepositories(String email) {
    return gitRepositoryRepository.findAllByUser_EmailOrderByCreatedAtDesc(email)
            .stream()
            .map(repository -> new GitRepositoryResponse(
                    repository.getId(), repository.getName(), repository.getUrl(),
                    repository.getOwner(), repository.getCreatedAt()))
            .toList();
}
```

Add `import java.util.List;`.

In `RepositoryController`, add imports `java.util.List` and `org.springframework.web.bind.annotation.GetMapping`, then add:

```java
@GetMapping
public ResponseEntity<List<GitRepositoryResponse>> getRepositories(
        Authentication authentication) {
    return ResponseEntity.ok(
            repositoryService.getRepositories(authentication.getName()));
}
```

The frontend uses `GET /api/v1/repositories` and expects a JSON array containing `id`, `name`, `url`, `owner`, and `createdAt`.

## 2. Add profile read/update and password change (required for Settings)

The supplied backend has signup and login only. It does not have profile or password-management endpoints. Create two DTOs:

`src/main/java/com/securityauditor/user/dto/UpdateProfileRequest.java`

```java
package com.securityauditor.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public class UpdateProfileRequest {
    @NotBlank private String name;
    @NotBlank @Email private String email;
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
}
```

`src/main/java/com/securityauditor/user/dto/ChangePasswordRequest.java`

```java
package com.securityauditor.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class ChangePasswordRequest {
    @NotBlank private String currentPassword;
    @NotBlank @Size(min = 8) private String newPassword;
    public String getCurrentPassword() { return currentPassword; }
    public void setCurrentPassword(String value) { currentPassword = value; }
    public String getNewPassword() { return newPassword; }
    public void setNewPassword(String value) { newPassword = value; }
}
```

In `UserRepository.java`, add:

```java
boolean existsByEmailAndIdNot(String email, Long id);
```

In `UserService.java`, add imports for `UpdateProfileRequest`, `ChangePasswordRequest`, and `InvalidCredentialsException` (or use `IllegalArgumentException`), then add:

```java
public UserResponse getProfile(String email) {
    User user = userRepository.findByEmail(email)
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
    return new UserResponse(user.getId(), user.getName(), user.getEmail());
}

public UserResponse updateProfile(String currentEmail, UpdateProfileRequest request) {
    User user = userRepository.findByEmail(currentEmail)
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
    if (userRepository.existsByEmailAndIdNot(request.getEmail(), user.getId())) {
        throw new IllegalArgumentException("Email already exists");
    }
    user.setName(request.getName());
    user.setEmail(request.getEmail());
    User saved = userRepository.save(user);
    return new UserResponse(saved.getId(), saved.getName(), saved.getEmail());
}

public void changePassword(String email, ChangePasswordRequest request) {
    User user = userRepository.findByEmail(email)
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
    if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
        throw new IllegalArgumentException("Current password is incorrect");
    }
    user.setPassword(passwordEncoder.encode(request.getNewPassword()));
    userRepository.save(user);
}
```

In `UserController.java`, add imports for `Authentication`, `GetMapping`, `PutMapping`, `ChangePasswordRequest`, and `UpdateProfileRequest`, then add:

```java
@GetMapping("/me")
public ResponseEntity<UserResponse> getProfile(Authentication authentication) {
    return ResponseEntity.ok(userService.getProfile(authentication.getName()));
}

@PutMapping("/me")
public ResponseEntity<UserResponse> updateProfile(
        @Valid @RequestBody UpdateProfileRequest request,
        Authentication authentication) {
    return ResponseEntity.ok(userService.updateProfile(authentication.getName(), request));
}

@PutMapping("/me/password")
public ResponseEntity<Void> changePassword(
        @Valid @RequestBody ChangePasswordRequest request,
        Authentication authentication) {
    userService.changePassword(authentication.getName(), request);
    return ResponseEntity.noContent().build();
}
```

These endpoints are protected by the existing `anyRequest().authenticated()` security rule. No database schema change is needed; the existing `users` table already stores name, email, and password hash. After changing the email, the current JWT still contains the old email until the user signs in again; have the frontend sign the user out after an email change or implement token refresh.

## 3. Optional backend APIs not present in supplied source

- Repository deletion: no `DELETE /api/v1/repositories/{id}` endpoint. The frontend intentionally does not show a fake delete action.
- Server-persisted notifications/preferences: no notification or workspace-preferences entity/controller exists. Notifications and appearance preferences are browser-local only.
- Role-based access: no role model/authorization rules were found.
- Pagination: existing list/history APIs do not expose pagination parameters.

Do not add these until you decide they are required. If adding repository deletion, enforce ownership by user email before deleting.

## 4. Important scan workflow verification

The scan service triggers a GitHub Actions `workflow_dispatch` with `scan_id`, then polls the workflow and downloads the `semgrep-results` artifact. The checked-in workflow runs Semgrep against the repository checked out by GitHub Actions. Confirm that the GitHub App installation has permission to dispatch workflows, read workflow runs, and download artifacts for each target repository. Private repository access depends on the GitHub App installation permissions.

The current workflow's dispatch input is named `scan_id`, matching the backend code. If a scan remains Running or status requests return 500 while the workflow is still starting, inspect the backend `findSemgrepWorkflowRun` behavior and GitHub Actions run logs. The frontend does not fabricate a Completed state.

## 5. CORS and environment

The supplied `CorsConfig.java` already allows `http://localhost:5173` and `http://localhost:5174`, and permits GET/POST/PUT/DELETE/OPTIONS with Authorization headers. Keep it aligned with the actual Vite origin. The backend uses environment variables `DB_PASSWORD`, `JWT_SECRET`, `GITHUB_APP_ID`, `GITHUB_APP_PRIVATE_KEY_PATH`, `GITHUB_APP_INSTALLATION_ID`, and `GROQ_API_KEY`; do not commit real values.
