package com.example.bankcards.repository;

import com.example.bankcards.entity.CardId;
import com.example.bankcards.entity.IdempotencyKey;
import com.example.bankcards.entity.UserId;
import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;
import java.util.function.Function;
import org.hibernate.type.SqlTypes;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.AbstractClassJavaType;
import org.hibernate.type.descriptor.java.ImmutableMutabilityPlan;
import org.hibernate.type.descriptor.java.UUIDJavaType;
import org.hibernate.type.descriptor.jdbc.JdbcType;
import org.hibernate.type.descriptor.jdbc.JdbcTypeIndicators;
import org.jspecify.annotations.Nullable;

/**
 * A typed identifier as a basic type of Hibernate, stored as a {@code uuid}. Being a basic type, it
 * maps the same way as an aggregate's own identifier and as a reference to another aggregate;
 * Hibernate refuses an attribute converter on an identifier.
 */
final class IdentifierJavaType<T> extends AbstractClassJavaType<T> {

  static final IdentifierJavaType<UserId> USER_ID =
      new IdentifierJavaType<>(UserId.class, UserId::new, UserId::value);
  static final IdentifierJavaType<CardId> CARD_ID =
      new IdentifierJavaType<>(CardId.class, CardId::new, CardId::value);
  static final IdentifierJavaType<IdempotencyKey> IDEMPOTENCY_KEY =
      new IdentifierJavaType<>(IdempotencyKey.class, IdempotencyKey::new, IdempotencyKey::value);

  @Serial private static final long serialVersionUID = 1L;

  private final Conversion<UUID, T> wrap;
  private final Conversion<T, UUID> unwrap;

  private IdentifierJavaType(Class<T> type, Conversion<UUID, T> wrap, Conversion<T, UUID> unwrap) {
    super(type, ImmutableMutabilityPlan.instance());
    this.wrap = wrap;
    this.unwrap = unwrap;
  }

  @Override
  public JdbcType getRecommendedJdbcType(JdbcTypeIndicators indicators) {
    return indicators.getJdbcType(SqlTypes.UUID);
  }

  // The inverse of fromString: the bare UUID, not the record's own text.
  @Override
  public String toString(T identifier) {
    return unwrap.apply(identifier).toString();
  }

  @Override
  public T fromString(CharSequence text) {
    return wrap.apply(UUID.fromString(text.toString()));
  }

  @Override
  public <X> @Nullable X unwrap(@Nullable T identifier, Class<X> type, WrapperOptions options) {
    if (identifier == null) {
      return null;
    }
    if (type.isInstance(identifier)) {
      return type.cast(identifier);
    }
    return UUIDJavaType.INSTANCE.unwrap(unwrap.apply(identifier), type, options);
  }

  // A query parameter arrives already typed; a column value arrives as whatever the driver gives.
  @Override
  public <X> @Nullable T wrap(@Nullable X value, WrapperOptions options) {
    if (value == null) {
      return null;
    }
    if (getJavaTypeClass().isInstance(value)) {
      return getJavaTypeClass().cast(value);
    }
    UUID uuid = UUIDJavaType.INSTANCE.wrap(value, options);
    return uuid == null ? null : wrap.apply(uuid);
  }

  // The descriptor is Serializable, so the functions it holds are too.
  @FunctionalInterface
  private interface Conversion<A, B> extends Function<A, B>, Serializable {}
}
