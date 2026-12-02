package org.hibernate.bugs;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.testing.orm.junit.DomainModel;
import org.hibernate.testing.orm.junit.SessionFactory;
import org.hibernate.testing.orm.junit.SessionFactoryScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * An organization embeds a subscription with primitive columns and a one-to-many collection. Persisting a job that
 * references the detached organization makes Hibernate read the organization's database snapshot to decide whether it
 * is transient (assigned id, no version). That works on ORM 7.4 and fails on 8.0.0.CR2 with a PropertyAccessException
 * on {@code Subscription.canInviteUsers}.
 *
 * <p>It passes on 8.0.0.CR2 without the {@code @OneToMany} in the embeddable, or with wrapper types for its fields.
 */
@DomainModel(
    annotatedClasses = {
      EmbeddableSnapshotTest.Organization.class,
      EmbeddableSnapshotTest.Product.class,
      EmbeddableSnapshotTest.Job.class
    })
@SessionFactory
class EmbeddableSnapshotTest {

  @Test
  void persistsAJobThatReferencesADetachedOrganization(SessionFactoryScope scope) {
    Organization organization = new Organization(UUID.randomUUID());
    organization.subscription.canInviteUsers = true;
    organization.subscription.limitQuantity = 3;
    organization.subscription.products.add(new Product(UUID.randomUUID(), "pro"));
    scope.inTransaction(session -> session.persist(organization));
    UUID jobId = UUID.randomUUID();

    scope.inTransaction(session -> session.persist(new Job(jobId, organization)));

    scope.inTransaction(
        session -> assertThat(session.find(Job.class, jobId).organization.id).isEqualTo(organization.id));
  }

  @AfterEach
  void dropData(SessionFactoryScope scope) {
    scope.dropData();
  }

  @Entity(name = "Organization")
  @Table(name = "organization")
  static class Organization {
    @Id UUID id;

    @Embedded Subscription subscription = new Subscription();

    Organization() {}

    Organization(UUID id) {
      this.id = id;
    }
  }

  @Embeddable
  static class Subscription {
    @Column(name = "subscription_limit_quantity", nullable = false)
    int limitQuantity;

    @Column(name = "subscription_can_invite_users", nullable = false)
    boolean canInviteUsers;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", nullable = false)
    List<Product> products = new ArrayList<>();
  }

  @Entity(name = "Product")
  @Table(name = "subscription_product")
  static class Product {
    @Id UUID id;

    String name;

    Product() {}

    Product(UUID id, String name) {
      this.id = id;
      this.name = name;
    }
  }

  @Entity(name = "Job")
  @Table(name = "job")
  static class Job {
    @Id UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    Organization organization;

    Job() {}

    Job(UUID id, Organization organization) {
      this.id = id;
      this.organization = organization;
    }
  }
}
