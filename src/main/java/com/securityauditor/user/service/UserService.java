package com.securityauditor.user.service;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.securityauditor.user.dto.ChangePasswordRequest;
import com.securityauditor.user.dto.CreateUserRequest;
import com.securityauditor.user.dto.UpdateProfileRequest;
import com.securityauditor.user.dto.UserResponse;
import com.securityauditor.user.entity.User;
import com.securityauditor.user.exception.EmailAlreadyExistsException;
import com.securityauditor.user.repository.UserRepository;

@Service
public class UserService {

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;

	public UserService(
	        UserRepository userRepository,
	        PasswordEncoder passwordEncoder) {

	    this.userRepository = userRepository;
	    this.passwordEncoder = passwordEncoder;
	}

    public UserResponse createUser(CreateUserRequest request) {

        if (userRepository.existsByEmail(request.getEmail())) {
        	throw new EmailAlreadyExistsException("Email already exists");
        }

        String hashedPassword =
                passwordEncoder.encode(request.getPassword());

        User user = new User(
                request.getName(),
                request.getEmail(),
                hashedPassword
        );

        User savedUser = userRepository.save(user);

        return new UserResponse(
                savedUser.getId(),
                savedUser.getName(),
                savedUser.getEmail()
        );
    }

public UserResponse getProfile(String email) {

    User user = userRepository.findByEmail(email)
            .orElseThrow(() ->
                    new IllegalArgumentException("User not found"));

    return new UserResponse(
            user.getId(),
            user.getName(),
            user.getEmail());
}


public UserResponse updateProfile(
        String currentEmail,
        UpdateProfileRequest request) {

    User user = userRepository.findByEmail(currentEmail)
            .orElseThrow(() ->
                    new IllegalArgumentException("User not found"));

    if (userRepository.existsByEmailAndIdNot(
            request.getEmail(), user.getId())) {

        throw new IllegalArgumentException(
                "Email already exists");
    }

    user.setName(request.getName());
    user.setEmail(request.getEmail());

    User saved = userRepository.save(user);

    return new UserResponse(
            saved.getId(),
            saved.getName(),
            saved.getEmail());
}


public void changePassword(
        String email,
        ChangePasswordRequest request) {

    User user = userRepository.findByEmail(email)
            .orElseThrow(() ->
                    new IllegalArgumentException("User not found"));

    if (!passwordEncoder.matches(
            request.getCurrentPassword(),
            user.getPassword())) {

        throw new IllegalArgumentException(
                "Current password is incorrect");
    }

    user.setPassword(
            passwordEncoder.encode(request.getNewPassword()));

    userRepository.save(user);
}

}