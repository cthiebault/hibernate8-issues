package org.hibernate.bugs;

import static jakarta.persistence.FetchType.LAZY;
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
 * Inserting a file and a parser job that references it in one flush works on ORM 7.4. On 8.0.0.CR2 the job can be
 * inserted first with a null file_id, to be patched afterwards, and the check constraint rejects that row.
 *
 * <ul>
 *   <li>ParserJob.file is {@code @OneToOne(optional = false) @JoinColumn(nullable = false)}. The column is nullable in
 *       the single job table, and a check constraint requires it for parser jobs.
 *   <li>File maps it back as {@code @OneToOne(mappedBy = "file")}, optional by default.
 *   <li>file.generated_by_job_id, a nullable foreign key to job, closes the job -> file -> job cycle. It stays null
 *       here.
 * </ul>
 *
 * <p>The planner breaks the cycle either at file.generated_by_job_id, which works, or at job.file_id, which fails.
 * Which one depends on the iteration order of the mapping, so renaming this class or its entities can make it pass.
 * Without the inverse {@code File.parserJob} it passes whatever the order: job.file_id is then never a candidate.
 * It is the mirror image of HHH-21327: the foreign key takes its nullability from the inverse side.
 */
@DomainModel(
    annotatedClasses = {
      GraphFlushRequiredKeyTest.File.class,
      GraphFlushRequiredKeyTest.Job.class,
      GraphFlushRequiredKeyTest.ParserJob.class
    })
// The schema is written by hand, as Liquibase does in the real application.
@SessionFactory(exportSchema = false)
class GraphFlushRequiredKeyTest {

  @BeforeEach
  void createSchema(SessionFactoryScope scope) {
    scope.inTransaction(
        session -> {
          session.createNativeMutationQuery("create table job (dtype varchar(31) not null, id uuid primary key, "
              + "file_id uuid, constraint ck_parser_file check (dtype <> 'ParserJob' or file_id is not null))")
              .executeUpdate();
          session.createNativeMutationQuery("create table file (id uuid primary key, generated_by_job_id uuid "
              + "references job)").executeUpdate();
          session.createNativeMutationQuery("alter table job add foreign key (file_id) references file")
              .executeUpdate();
        });
  }

  @Test
  void insertsAFileAndItsParserJobInOneFlush(SessionFactoryScope scope) {
    UUID fileId = UUID.randomUUID();
    UUID jobId = UUID.randomUUID();

    scope.inTransaction(
        session -> {
          File file = new File(fileId);
          session.persist(file);
          session.persist(new ParserJob(jobId, file));
        });

    scope.inTransaction(
        session ->
            assertThat(
                    session
                        .createSelectionQuery("select j.file.id from ParserJob j where j.id = :id", UUID.class)
                        .setParameter("id", jobId)
                        .getSingleResult())
                .isEqualTo(fileId));
  }

  @AfterEach
  void dropSchema(SessionFactoryScope scope) {
    scope.inTransaction(session -> session.createNativeMutationQuery("drop all objects").executeUpdate());
  }

  @Entity(name = "File")
  @Table(name = "file")
  static class File {
    @Id UUID id;

    @ManyToOne(fetch = LAZY)
    @JoinColumn(name = "generated_by_job_id")
    Job generatedBy;

    @OneToOne(mappedBy = "file", fetch = LAZY)
    ParserJob parserJob;

    File() {}

    File(UUID id) {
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
