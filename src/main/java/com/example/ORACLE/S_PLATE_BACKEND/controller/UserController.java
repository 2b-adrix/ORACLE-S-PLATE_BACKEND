package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/users")
public class UserController {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    // Admin: get all users
    @GetMapping
    public List<User> getAllUsers() {
        return userRepository.findAll();
    }

    // Admin: get pending sellers
    @GetMapping("/pending-sellers")
    public List<User> getPendingSellers() {
        return userRepository.findAll().stream()
                .filter(u -> "seller".equals(u.getRole()) && "pending".equals(u.getStatus()))
                .collect(Collectors.toList());
    }

    // Admin: get delivery drivers
    @GetMapping("/delivery")
    public List<User> getDeliveryUsers() {
        return userRepository.findAll().stream()
                .filter(u -> "delivery".equals(u.getRole()))
                .collect(Collectors.toList());
    }

    // Get single user
    @GetMapping("/{id}")
    public ResponseEntity<User> getUserById(@PathVariable String id) {
        return userRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // Update user profile
    @PutMapping("/{id}")
    public ResponseEntity<User> updateUser(@PathVariable String id,
                                           @RequestBody Map<String, String> updates) {
        return userRepository.findById(id).map(user -> {
            if (updates.containsKey("name")) user.setName(updates.get("name"));
            if (updates.containsKey("profileImage")) user.setProfileImage(updates.get("profileImage"));
            if (updates.containsKey("password")) {
                user.setPassword(passwordEncoder.encode(updates.get("password")));
            }
            return ResponseEntity.ok(userRepository.save(user));
        }).orElse(ResponseEntity.notFound().build());
    }

    // Admin: update user role
    @PutMapping("/{id}/role")
    public ResponseEntity<User> updateUserRole(@PathVariable String id,
                                               @RequestBody Map<String, String> body) {
        return userRepository.findById(id).map(user -> {
            user.setRole(body.get("role"));
            return ResponseEntity.ok(userRepository.save(user));
        }).orElse(ResponseEntity.notFound().build());
    }

    // Admin: approve seller
    @PutMapping("/{id}/approve")
    public ResponseEntity<User> approveSeller(@PathVariable String id) {
        return userRepository.findById(id).map(user -> {
            user.setStatus("approved");
            return ResponseEntity.ok(userRepository.save(user));
        }).orElse(ResponseEntity.notFound().build());
    }

    // Admin: decline/reject seller
    @PutMapping("/{id}/decline")
    public ResponseEntity<User> declineSeller(@PathVariable String id) {
        return userRepository.findById(id).map(user -> {
            user.setStatus("rejected");
            return ResponseEntity.ok(userRepository.save(user));
        }).orElse(ResponseEntity.notFound().build());
    }

    // Admin: delete user
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteUser(@PathVariable String id) {
        userRepository.deleteById(id);
        return ResponseEntity.ok().build();
    }
}
