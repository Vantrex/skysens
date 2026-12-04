package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to {@code hypixel_resource_cache}. */
interface ResourceCacheJpaRepository extends JpaRepository<ResourceCacheEntity, String> {
}
