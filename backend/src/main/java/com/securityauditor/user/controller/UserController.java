package com.securityauditor.user.controller;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.securityauditor.user.dto.ChangePasswordRequest;
import com.securityauditor.user.dto.CreateUserRequest;
import com.securityauditor.user.dto.UpdateProfileRequest;
import com.securityauditor.user.dto.UserResponse;
import com.securityauditor.user.service.UserService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<UserResponse> createUser(
            @Valid @RequestBody CreateUserRequest request) {

        UserResponse response = userService.createUser(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

@GetMapping("/me")
public ResponseEntity<UserResponse> getProfile(
        Authentication authentication) {

    return ResponseEntity.ok(
            userService.getProfile(authentication.getName()));
}


@PutMapping("/me")
public ResponseEntity<UserResponse> updateProfile(
        @Valid @RequestBody UpdateProfileRequest request,
        Authentication authentication) {

    return ResponseEntity.ok(
            userService.updateProfile(
                    authentication.getName(),
                    request));
}


@PutMapping("/me/password")
public ResponseEntity<Void> changePassword(
        @Valid @RequestBody ChangePasswordRequest request,
        Authentication authentication) {

    userService.changePassword(
            authentication.getName(),
            request);

    return ResponseEntity.noContent().build();
}

}