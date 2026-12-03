package com.example.bankcards.repository;

import org.hibernate.boot.model.TypeContributions;
import org.hibernate.boot.model.TypeContributor;
import org.hibernate.service.ServiceRegistry;

/**
 * Registers the typed identifiers with Hibernate as basic types. Hibernate finds it through the
 * Java service loader, before it reads the mapping.
 */
public final class IdentifierTypes implements TypeContributor {

  @Override
  public void contribute(TypeContributions contributions, ServiceRegistry serviceRegistry) {
    contributions.contributeJavaType(IdentifierJavaType.USER_ID);
    contributions.contributeJavaType(IdentifierJavaType.CARD_ID);
    contributions.contributeJavaType(IdentifierJavaType.IDEMPOTENCY_KEY);
  }
}
