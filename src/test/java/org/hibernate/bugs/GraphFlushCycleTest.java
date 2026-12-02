package org.hibernate.bugs;

import static jakarta.persistence.InheritanceType.SINGLE_TABLE;
import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.testing.orm.junit.DomainModel;
import org.hibernate.testing.orm.junit.SessionFactory;
import org.hibernate.testing.orm.junit.SessionFactoryScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Inserting a flight and its conversion job in one flush works on ORM 7.4 and fails on 8.0.0.CR2 with "Unbreakable
 * cycle detected for SCC: {flight#INSERT, job#INSERT}".
 *
 * <ul>
 *   <li>flight.conversion_job_id is a nullable foreign key to job, so the cycle can be broken by inserting the flight
 *       with a null key and patching it.
 *   <li>The job side maps it back as {@code @OneToOne(mappedBy = "conversionJob", optional = false)}.
 *   <li>Another job subtype in the same single table has a required job.flight_id foreign key, which adds the
 *       flight -> job edge. It is never persisted here.
 * </ul>
 *
 * <p>It passes on 8.0.0.CR2 without {@code optional = false} on the inverse side, or with
 * {@code hibernate.flush.queue.type=legacy}.
 */
@DomainModel(
    annotatedClasses = {
      GraphFlushCycleTest.Flight.class,
      GraphFlushCycleTest.Job.class,
      GraphFlushCycleTest.ConversionJob.class,
      GraphFlushCycleTest.SnapshotJob.class
    })
// The schema is written by hand, as Liquibase does in the real application: job.flight_id stays nullable because only
// one job subtype uses it.
@SessionFactory(exportSchema = false)
class GraphFlushCycleTest {

  @BeforeEach
  void createSchema(SessionFactoryScope scope) {
    scope.inTransaction(
        session -> {
          session.createNativeMutationQuery("create table job (dtype varchar(31) not null, id uuid primary key, "
              + "flight_id uuid)").executeUpdate();
          session.createNativeMutationQuery("create table flight (id uuid primary key, conversion_job_id uuid "
              + "unique references job)").executeUpdate();
          session.createNativeMutationQuery("alter table job add foreign key (flight_id) references flight")
              .executeUpdate();
        });
  }

  @Test
  void insertsAFlightAndItsConversionJobInOneFlush(SessionFactoryScope scope) {
    UUID flightId = UUID.randomUUID();
    UUID jobId = UUID.randomUUID();

    scope.inTransaction(
        session -> {
          Flight flight = new Flight(flightId);
          ConversionJob job = new ConversionJob(jobId, flight);
          flight.conversionJob = job;
          session.persist(flight);
          session.persist(job);
        });

    scope.inTransaction(
        session ->
            assertThat(
                    session
                        .createSelectionQuery("select f.conversionJob.id from Flight f where f.id = :id", UUID.class)
                        .setParameter("id", flightId)
                        .getSingleResult())
                .isEqualTo(jobId));
  }

  @AfterEach
  void dropSchema(SessionFactoryScope scope) {
    scope.inTransaction(session -> session.createNativeMutationQuery("drop all objects").executeUpdate());
  }

  @Entity(name = "Flight")
  @Table(name = "flight")
  static class Flight {
    @Id UUID id;

    @OneToOne
    @JoinColumn(name = "conversion_job_id")
    ConversionJob conversionJob;

    Flight() {}

    Flight(UUID id) {
      this.id = id;
    }
  }

  @Entity(name = "Job")
  @Table(name = "job")
  @Inheritance(strategy = SINGLE_TABLE)
  abstract static class Job {
    @Id UUID id;

    Job() {}

    Job(UUID id) {
      this.id = id;
    }
  }

  @Entity(name = "ConversionJob")
  static class ConversionJob extends Job {
    @OneToOne(mappedBy = "conversionJob", optional = false)
    Flight flight;

    ConversionJob() {}

    ConversionJob(UUID id, Flight flight) {
      super(id);
      this.flight = flight;
    }
  }

  @Entity(name = "SnapshotJob")
  static class SnapshotJob extends Job {
    @ManyToOne(optional = false)
    @JoinColumn(name = "flight_id", nullable = false)
    Flight flight;
  }
}
