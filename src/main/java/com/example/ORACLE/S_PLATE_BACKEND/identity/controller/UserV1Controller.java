package com.example.ORACLE.S_PLATE_BACKEND.identity.controller;

import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.UpdateProfileRequest;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.UserDto;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.UserAccountService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users")
public class UserV1Controller {

    private final UserAccountService userAccountService;

    public UserV1Controller(UserAccountService userAccountService) {
        this.userAccountService = userAccountService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserDto> me(Authentication auth) {
        return ResponseEntity.ok(userAccountService.getProfile(auth.getName()));
    }

    @PutMapping("/me")
    public ResponseEntity<UserDto> updateMe(@Valid @RequestBody UpdateProfileRequest request,
                                            Authentication auth) {
        return ResponseEntity.ok(userAccountService.updateProfile(auth.getName(), request));
    }
}
