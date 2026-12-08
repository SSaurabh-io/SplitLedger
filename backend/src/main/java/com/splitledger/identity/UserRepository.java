package com.splitledger.identity;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);
    Optional<User> findByUpiIdIgnoreCase(String upiId);
    boolean existsByEmailIgnoreCase(String email);
}
