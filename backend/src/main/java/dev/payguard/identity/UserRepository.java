package dev.payguard.identity;

import dev.payguard.security.Role;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<AppUser, UUID> {
    Optional<AppUser> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    List<AppUser> findByMerchantIdOrderByCreatedAtAsc(UUID merchantId);
    List<AppUser> findByMerchantIdAndActiveTrueAndRoleIn(UUID merchantId, Collection<Role> roles);
    long countByMerchantId(UUID merchantId);
}
