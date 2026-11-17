package com.example.ORACLE.S_PLATE_BACKEND.repository;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, String> {
    Optional<User> findByEmail(String email);
}