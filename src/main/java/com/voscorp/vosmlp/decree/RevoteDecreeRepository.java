package com.voscorp.vosmlp.decree;

import com.voscorp.vosmlp.auth.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RevoteDecreeRepository extends JpaRepository<RevoteDecree, Long> {
    List<RevoteDecree> findByStatus(DecreeStatus status);
    List<RevoteDecree> findByCuratorAndStatusOrderByDeadlineAsc(AppUser curator, DecreeStatus status);
    List<RevoteDecree> findTop20ByOrderByIssuedAtDesc();
}