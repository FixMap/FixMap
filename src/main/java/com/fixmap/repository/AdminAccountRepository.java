package com.fixmap.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.fixmap.domain.AdminAccount;

public interface AdminAccountRepository extends JpaRepository<AdminAccount, String> {

    boolean existsByEmailIgnoreCase(String email);
}
