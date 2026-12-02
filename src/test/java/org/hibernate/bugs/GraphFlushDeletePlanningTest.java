package org.hibernate.bugs;

import static jakarta.persistence.CascadeType.REMOVE;
import static jakarta.persistence.FetchType.LAZY;
import static jakarta.persistence.InheritanceType.SINGLE_TABLE;
import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.testing.orm.junit.DomainModel;
import org.hibernate.testing.orm.junit.SessionFactory;
import org.hibernate.testing.orm.junit.SessionFactoryScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Removing a flight cascades to its 300 maps and their 300 viewer jobs: 601 deletes in one flush. ORM 7.4 runs it in
 * about 0.1 s. On 8.0.0.CR2 planning the flush grows much faster than the row count: about 3 s for 200 maps, 47 s for
 * 400.
 *
 * <p>Each map owns its viewer job through map.viewer_job_id. An export job subtype, never persisted, maps job.map_id back
 * to the map table, so the tables form a map -> job -> map cycle although the rows do not. Without that subtype the
 * same flush takes about 0.2 s for 400 maps.
 */
@DomainModel(
    annotatedClasses = {
      GraphFlushDeletePlanningTest.Flight.class,
      GraphFlushDeletePlanningTest.FlightMap.class,
      GraphFlushDeletePlanningTest.Job.class,
      GraphFlushDeletePlanningTest.ViewerJob.class,
      GraphFlushDeletePlanningTest.ExportJob.class
    })
@SessionFactory
class GraphFlushDeletePlanningTest {
  private static final int MAPS = 300;

  @Test
  void removesAFlightWithManyMapsInSeconds(SessionFactoryScope scope) {
    UUID flightId = UUID.randomUUID();
    scope.inTransaction(
        session -> {
          Flight flight = new Flight(flightId);
          session.persist(flight);
          for (int i = 0; i < MAPS; i++) {
            FlightMap map = new FlightMap(flight, new ViewerJob());
            flight.maps.add(map);
            session.persist(map.viewerJob);
            session.persist(map);
          }
        });

    long start = System.nanoTime();
    scope.inTransaction(session -> session.remove(session.find(Flight.class, flightId)));

    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
  }

  @AfterEach
  void dropData(SessionFactoryScope scope) {
    scope.dropData();
  }

  @Entity(name = "Flight")
  @Table(name = "flight")
  static class Flight {
    @Id UUID id;

    @OneToMany(mappedBy = "flight", cascade = REMOVE)
    List<FlightMap> maps = new ArrayList<>();

    Flight() {}

    Flight(UUID id) {
      this.id = id;
    }
  }

  @Entity(name = "FlightMap")
  @Table(name = "map")
  static class FlightMap {
    @Id UUID id = UUID.randomUUID();

    @ManyToOne(optional = false)
    Flight flight;

    @OneToOne(cascade = REMOVE, orphanRemoval = true, fetch = LAZY)
    @JoinColumn(name = "viewer_job_id", unique = true)
    ViewerJob viewerJob;

    FlightMap() {}

    FlightMap(Flight flight, ViewerJob viewerJob) {
      this.flight = flight;
      this.viewerJob = viewerJob;
    }
  }

  @Entity(name = "Job")
  @Table(name = "job")
  @Inheritance(strategy = SINGLE_TABLE)
  abstract static class Job {
    @Id UUID id = UUID.randomUUID();
  }

  @Entity(name = "ViewerJob")
  static class ViewerJob extends Job {}

  @Entity(name = "ExportJob")
  static class ExportJob extends Job {
    @ManyToOne(fetch = LAZY)
    @JoinColumn(name = "map_id")
    FlightMap map;
  }
}
