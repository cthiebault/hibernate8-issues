# Hibernate ORM 8 issues

Minimal reproducers for regressions in Hibernate ORM 8.0.0.CR2, found while moving an application from Quarkus 3.40
(ORM 7.4.9) to Quarkus 4.0.1 (ORM 8.0.0.CR2).
Every test passes on 7.4.9 and fails on 8.0.0.CR2.
They use Hibernate's own `hibernate-testing` harness and H2.

```bash
./gradlew test                                # 8.0.0.CR2: every test fails
./gradlew test -Phibernate=7.4.9.Final        # every test passes
./gradlew test --tests '*GraphFlushDeleteCycleTest' -Phibernate=8.0.0.CR2
```

| Test | Issue | Failure on 8.0.0.CR2 | Passes on 8.0.0.CR2 when |
|---|---|---|---|
| `GraphFlushCycleTest` | [HHH-21327](https://hibernate.atlassian.net/browse/HHH-21327) | `IllegalStateException: Unbreakable cycle detected for SCC: {flight#INSERT, job#INSERT}` | the inverse `@OneToOne(mappedBy = …)` drops `optional = false`, or `hibernate.flush.queue.type=legacy` |
| `GraphFlushRequiredKeyTest` | [HHH-21327](https://hibernate.atlassian.net/browse/HHH-21327) | check constraint violation: the job is inserted before its file with a null `file_id` | the inverse `@OneToOne(mappedBy = "file")` is removed, or the classes are named differently |
| `EmbeddableSnapshotTest` | [HHH-21328](https://hibernate.atlassian.net/browse/HHH-21328) | `PropertyAccessException … Subscription.canInviteUsers (getter)` from `getDatabaseSnapshot` | the embeddable has no `@OneToMany`, or its fields use wrapper types |
| `GraphFlushDeleteCycleTest` | [HHH-21332](https://hibernate.atlassian.net/browse/HHH-21332) | foreign key violation on `delete from job` | the parser job is deleted in an earlier flush |
| `GraphFlushDeletePlanningTest` | [HHH-21334](https://hibernate.atlassian.net/browse/HHH-21334) | removing 300 maps with their jobs takes about 17 s (7.4.9: about 0.1 s) | no job subtype maps `job.map_id` back to the map table |
| `ReferenceProxyTest` | [HHH-21333](https://hibernate.atlassian.net/browse/HHH-21333) | a final `hashCode()` calling `getId()` initializes the proxy of an abstract entity | `getId()` is called directly, or the reference is to a concrete class |
| `GraphFlushSingleTableOptionalTest` | [HHH-21336](https://hibernate.atlassian.net/browse/HHH-21336) | check constraint violation: the parser job is inserted before its file with a null `file_id`, against the check Hibernate generated for the single-table subtype | `@JoinColumn(nullable = false)` is added, which makes Hibernate generate `file_id not null` instead |

Each test class documents its mapping and what changes the outcome.
Most graph-flush tests write their schema by hand, as Liquibase does in the application, because the generated schema
makes some nullable columns `NOT NULL`; `GraphFlushSingleTableOptionalTest` uses the schema Hibernate generates.
`ReferenceProxyTest` runs bytecode-enhanced (`@BytecodeEnhanced`), as Quarkus enhances every entity.

CI runs every test on both versions.
The 7.4.9 job must pass; the 8.0.0.CR2 job lists each test's outcome in its summary without failing the build.
To try other versions, run the workflow by hand with a JSON list such as `["8.0.0.Final"]`.

Licensed under the [Apache License 2.0](LICENSE).
