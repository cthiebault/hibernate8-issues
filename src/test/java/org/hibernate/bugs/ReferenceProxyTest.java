package org.hibernate.bugs;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.hibernate.engine.spi.ManagedEntity;
import org.hibernate.testing.bytecode.enhancement.extension.BytecodeEnhanced;
import org.hibernate.testing.orm.junit.DomainModel;
import org.hibernate.testing.orm.junit.SessionFactory;
import org.hibernate.testing.orm.junit.SessionFactoryScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A reference to an abstract entity with subclasses is a proxy. On ORM 7.4, calling its final {@code hashCode()}, which
 * reads the id through {@code getId()}, leaves the proxy uninitialized. On 8.0.0.CR2, with bytecode enhancement as
 * Quarkus applies it, the call initializes the proxy.
 *
 * <p>It passes on 8.0.0.CR2 when {@code getId()} is called directly on the proxy, or for a reference to a concrete leaf
 * entity (an enhanced proxy).
 */
@BytecodeEnhanced
@DomainModel(
    annotatedClasses = {ReferenceProxyTest.MapEntity.class, ReferenceProxyTest.FlightMap.class,
      ReferenceProxyTest.AssetMap.class})
@SessionFactory
class ReferenceProxyTest {

  @Test
  void hashCodeKeepsAReferenceToAnAbstractEntityUninitialized(SessionFactoryScope scope) {
    assertThat(ManagedEntity.class).isAssignableFrom(FlightMap.class);
    UUID id = UUID.randomUUID();
    scope.inTransaction(session -> session.persist(new FlightMap(id)));

    scope.inTransaction(
        session -> {
          MapEntity reference = session.getReference(MapEntity.class, id);
          assertThat(reference.hashCode()).isEqualTo(id.hashCode());
          assertThat(Hibernate.isInitialized(reference)).isFalse();
        });
  }

  @AfterEach
  void dropData(SessionFactoryScope scope) {
    scope.dropData();
  }

  @Entity(name = "MapEntity")
  @Table(name = "map")
  abstract static class MapEntity {
    @Id UUID id;

    MapEntity() {}

    MapEntity(UUID id) {
      this.id = id;
    }

    public UUID getId() {
      return id;
    }

    @Override
    public final boolean equals(Object other) {
      return this == other || other instanceof MapEntity map && getId().equals(map.getId());
    }

    @Override
    public final int hashCode() {
      return getId().hashCode();
    }
  }

  @Entity(name = "FlightMap")
  static class FlightMap extends MapEntity {
    FlightMap() {}

    FlightMap(UUID id) {
      super(id);
    }
  }

  @Entity(name = "AssetMap")
  static class AssetMap extends MapEntity {}
}
