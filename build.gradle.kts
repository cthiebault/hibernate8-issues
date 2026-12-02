plugins {
  java
}

// ./gradlew test runs on ORM 8; ./gradlew test -Phibernate=7.4.9.Final runs the same tests on the version Quarkus 3.40 uses
val hibernate = providers.gradleProperty("hibernate").getOrElse("8.0.0.CR2")

repositories {
  mavenCentral()
}

dependencies {
  testImplementation("org.hibernate.orm:hibernate-core:$hibernate")
  testImplementation("org.hibernate.orm:hibernate-testing:$hibernate")
  testImplementation("org.assertj:assertj-core:3.27.7")
  testRuntimeOnly("com.h2database:h2:2.4.240")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
  useJUnitPlatform()
  // Runs @BytecodeEnhanced classes enhanced, as Quarkus enhances every entity
  systemProperty("hibernate.testing.bytecode.enhancement.extension.engine.enabled", "true")
  outputs.upToDateWhen { false }
  testLogging {
    events("passed", "failed", "skipped")
    showExceptions = true
    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
  }
}
