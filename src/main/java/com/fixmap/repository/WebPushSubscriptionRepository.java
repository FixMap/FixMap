package com.fixmap.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import com.fixmap.domain.WebPushSubscription;

public interface WebPushSubscriptionRepository extends JpaRepository<WebPushSubscription, String> {
    List<WebPushSubscription> findByAccountId(long accountId);

    List<WebPushSubscription> findByAdministratorTrue();

    boolean existsByIdAndAccountId(String id, long accountId);

    @Transactional
    void deleteByIdAndAccountId(String id, long accountId);

    @Transactional
    void deleteByEndpoint(String endpoint);
}
