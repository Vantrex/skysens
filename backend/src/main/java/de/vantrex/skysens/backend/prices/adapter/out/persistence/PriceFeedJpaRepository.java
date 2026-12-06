package de.vantrex.skysens.backend.prices.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to {@code price_feed}. */
interface PriceFeedJpaRepository extends JpaRepository<PriceFeedEntity, String> {
}
