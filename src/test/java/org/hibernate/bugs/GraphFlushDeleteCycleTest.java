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
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.testing.orm.junit.DomainModel;
import org.hibernate.testing.orm.junit.SessionFactory;
import org.hibernate.testing.orm.junit.SessionFactoryScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Deleting a snapshot, its file, the job that generated the snapshot and a parser job of the file in one flush works on
 * ORM 7.4. On 8.0.0.CR2 the snapshot is deleted before the file that references it, and the foreign key rejects it.
 *
 * <p>The rows form no cycle: parser job -> file -> snapshot -> generation job. The tables do: job.file_id,
 * file.snapshot_id and snapshot.job_id make job -> file -> snapshot -> job.
 */
@DomainModel(
    annotatedClasses = {
      GraphFlushDeleteCycleTest.Snapshot.class,
      GraphFlushDeleteCycleTest.File.class,
      GraphFlushDeleteCycleTest.Job.class,
      GraphFlushDeleteCycleTest.GenerationJob.class,
      GraphFlushDeleteCycleTest.ParserJob.class
    })
// The schema is written by hand, as Liquibase does in the real application.
@SessionFactory(exportSchema = false)
class GraphFlushDeleteCycleTest {

  @BeforeEach
  void createSchema(SessionFactoryScope scope) {
    scope.inTransaction(
        session -> {
          session.createNativeMutationQuery("create table job (dtype varchar(31) not null, id uuid primary key, "
              + "file_id uuid unique)").executeUpdate();
          session.createNativeMutationQuery("create table snapshot (id uuid primary key, job_id uuid unique "
              + "references job)").executeUpdate();
          session.createNativeMutationQuery("create table file (id uuid primary key, snapshot_id uuid references "
              + "snapshot)").executeUpdate();
          session.createNativeMutationQuery("alter table job add foreign key (file_id) references file")
              .executeUpdate();
        });
  }

  @Test
  void deletesASnapshotWithItsFileAndJobsInOneFlush(SessionFactoryScope scope) {
    UUID snapshotId = UUID.randomUUID();

    scope.inTransaction(
        session -> {
          Snapshot snapshot = new Snapshot(snapshotId, new GenerationJob(UUID.randomUUID()));
          File file = new File(UUID.randomUUID(), snapshot);
          snapshot.files.add(file);
          file.parserJob = new ParserJob(UUID.randomUUID(), file);
          session.persist(snapshot.generationJob);
          session.persist(snapshot);
          session.persist(file);
          session.persist(file.parserJob);
        });

    scope.inTransaction(session -> session.remove(session.find(Snapshot.class, snapshotId)));

    scope.inTransaction(
        session ->
            assertThat(session.createSelectionQuery("select count(*) from Job", Long.class).getSingleResult())
                .isZero());
  }

  @AfterEach
  void dropSchema(SessionFactoryScope scope) {
    scope.inTransaction(session -> session.createNativeMutationQuery("drop all objects").executeUpdate());
  }

  @Entity(name = "Snapshot")
  @Table(name = "snapshot")
  static class Snapshot {
    @Id UUID id;

    @OneToOne(cascade = REMOVE, orphanRemoval = true, fetch = LAZY)
    @JoinColumn(name = "job_id", unique = true)
    GenerationJob generationJob;

    @OneToMany(mappedBy = "snapshot", cascade = REMOVE, orphanRemoval = true)
    Set<File> files = new HashSet<>();

    Snapshot() {}

    Snapshot(UUID id, GenerationJob generationJob) {
      this.id = id;
      this.generationJob = generationJob;
    }
  }

  @Entity(name = "File")
  @Table(name = "file")
  static class File {
    @Id UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "snapshot_id")
    Snapshot snapshot;

    @OneToOne(mappedBy = "file", cascade = REMOVE, orphanRemoval = true, fetch = LAZY)
    ParserJob parserJob;

    File() {}

    File(UUID id, Snapshot snapshot) {
      this.id = id;
      this.snapshot = snapshot;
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

  @Entity(name = "GenerationJob")
  static class GenerationJob extends Job {
    GenerationJob() {}

    GenerationJob(UUID id) {
      super(id);
    }
  }

  @Entity(name = "ParserJob")
  static class ParserJob extends Job {
    @OneToOne(fetch = LAZY, optional = false)
    @JoinColumn(name = "file_id", nullable = false)
    File file;

    ParserJob() {}

    ParserJob(UUID id, File file) {
      super(id);
      this.file = file;
    }
  }
}
