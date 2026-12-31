# M-Upgrade — ModResorts (Java 1.8 → Java 25)

## Job
- Application: Test_APP1 (ModResorts)
- Component: Test_Comp1
- Stack: Java
- Build tool: Maven (single-module WAR; Gradle build disabled, build.gradle renamed to build.gradle.hideme)
- Current version: Java 1.8
- Target version: Java 25

## Analysis summary
- Total issues: 5 (critical 2, high 2, medium 1, low 0), upgrade complexity "Moderate", estimated effort 6-12 hours, compatibility score 65.
- Breaking changes: 2 · Deprecated APIs found: 1 · Issue categories: framework-compatibility (3), build-configuration (3).
- Analysis summary fields: deprecatedApisFound 1, breakingChanges 2, compatibilityScore 65, upgradeComplexity Moderate, estimatedEffort 6-12 hours.

## Analysis issues
- issue-1 (critical, framework-compatibility): spring-webmvc 5.3.17 (Spring Framework 5.3) does not support Java 25. pom.xml line ~82. → fixed to 6.2.19.
- issue-2 (critical, framework-compatibility): spring-test 5.3.20 (Spring Framework 5.3) does not support Java 25. pom.xml line ~60. → fixed to 6.2.19.
- issue-3 (high, build-configuration): mockito-core 5.11.0 bundles Byte Buddy 1.14.x, which cannot read Java 25 class files. pom.xml line ~48. → fixed to 5.18.0 (Byte Buddy 1.17.5).
- issue-4 (high, build-configuration): mockito-junit-jupiter 5.8.0 does not know the target JDK. pom.xml line ~54. → fixed to 5.18.0 (matching core).
- issue-5 (medium, build-configuration): Gradle wrapper pins Gradle 8.6, which cannot run on Java 25. gradle/wrapper/gradle-wrapper.properties line 4. → fixed to gradle-9.9.4-bin.zip.

## Dependencies (analysis)
Incompatible:
- org.springframework:spring-webmvc 5.3.17 → 6.2.19 (recommended 6.2.x)
- org.springframework:spring-test 5.3.20 → 6.2.19 (recommended 6.2.x)
- org.mockito:mockito-core 5.11.0 → 5.18.0 (recommended 5.18.0)
- org.mockito:mockito-junit-jupiter 5.8.0 → 5.18.0 (recommended 5.11.0+, matched to core)

Upgradeable (no CVE named — left as-is): javax:javaee-api 7.0 (→8.0), com.ibm.websphere.appserver:was_public 9.0.0 (→9.0.x), com.microsoft.sqlserver:mssql-jdbc 12.8.1.jre8 (→12.10.0), com.fasterxml.jackson.core:jackson-databind 2.9.10 (→2.17.x), org.apache.logging.log4j:log4j-core 2.14.1 (→2.24.x), com.google.code.gson:gson 2.10.1 (→2.12.x), org.junit.jupiter:junit-jupiter-api 5.10.0 (→5.11.x), commons-collections 3.2.1 → 3.2.2 (CVE-2015-7501, applied).

Build-tool analysis: Maven 3.x (not pinned; maven-war-plugin 3.1.0, maven-resources-plugin 3.2.0; compiler/surefire not pinned; maven.compiler.source/target = 1.8; Gradle wrapper present but disabled pinning Gradle 8.6). Recommended: Maven 3.9.x with maven-compiler-plugin 3.13+ and maven-surefire-plugin 3.x.

## Transformation summary
- updatesCompleted: 9 fixed updates listed below (5 issue fixes + CVE fix + compiler release/pins + disabled Gradle build sync)
- updatesFailed: see "Changes not made" (build/tests not verified: unavailable WAS library)
- Files modified: 3 (+ this file)
- successRate: see summary.json
- description: Raised the Maven build to Java 25 (release 25, maven-compiler-plugin 3.16.0, maven-surefire-plugin 3.7.0), moved spring-webmvc/spring-test to Spring Framework 6.2.19 (Java 22-25-supported line), and moved mockito-core/mockito-junit-jupiter to 5.18.0 (Byte Buddy 1.17.5); raised the Gradle wrapper to Gradle 9.9.4; fixed commons-collections to 3.2.2 (CVE-2015-7501). No source code changed (no code imports org.springframework; the app keeps javax.* imports per the analysis). The project could not be compiled here because the IBM-specific com.ibm.websphere.appserver:was_public:jar:9.0.0 is not available on Maven Central and is not on the local repository.

## Changes made
See summary.json fixedUpdates. High level:
- pom.xml: maven.compiler.release=25 (was 1.8); maven-compiler-plugin 3.16.0 and maven-surefire-plugin 3.7.0 pinned; spring-webmvc 5.3.17→6.2.19; spring-test 5.3.20→6.2.19; mockito-core 5.11.0→5.18.0; mockito-junit-jupiter 5.8.0→5.18.0; commons-collections 3.2.1→3.2.2.
- gradle/wrapper/gradle-wrapper.properties: distributionUrl gradle-8.6-bin.zip → gradle-9.9.4-bin.zip.
- build.gradle.hideme: JavaVersion.VERSION_1_8 → JavaVersion.toVersion("25"); mockito-core/mockito-junit-jupiter 5.11.0/5.8.0 → 5.18.0; spring-test 5.3.20 → 6.2.19.

## Changes not made
- The build of the application was NOT verified here: it fails during dependency resolution because com.ibm.websphere.appserver:was_public:jar:9.0.0 (provided scope) cannot be downloaded — it is IBM WebSphere Application Server-specific, not on Maven Central; README.md says it must be installed from a WebSphere installation via mvn install:install-file. The error line: "Could not find artifact com.ibm.websphere.appserver:was_public:jar:9.0.0 in central-https (https://repo.maven.apache.org/maven2) -> [Help 1]". All other declared dependencies resolve from Maven Central. No tests were compiled or run (the failure occurs before compilation).
- No code changes were made to src/main/java (nothing there required Java-25 changes per the analysis; javax.* imports intentionally kept).

## Files changed
- pom.xml
- gradle/wrapper/gradle-wrapper.properties
- build.gradle.hideme
- M-UPGRADE.md (this record)

## Build, tests and target
- Build: NOT COMPLETE — fails at dependency resolution on the unavailable was_public artifact (see above). The pinned plugins (compiler 3.16.0, surefire 3.7.0), war plugin 3.1.0 and resources plugin resolved fine; all other dependency upgrades downloaded from Maven Central on Java 25.
- Tests: not run — there are no test sources in the project (the analysis confirms "No test sources exist in the project today"), and the build cannot reach the compile step here.
- Target check (check_target): recorded "Nothing to read: no compiled class under target/ or build/, and no project file" — because the build stopped before compilation. No Java 25 classes exist to verify.

## After the upgrade — post-transformation guidelines
- Before building with Maven, install the WAS-specific dependency into the local Maven repository (per README.md): mvn install:install-file -Dfile=<WAS>/was_public.jar -DpomFile=<WAS>/was_public-9.0.0.pom, or add the WAS Maven repository to pom.xml.
- The application remains a javax.* (Java EE 7-era) WAR — do NOT migrate javax.* imports to jakarta.* here; the Spring Framework 6.2.19 dependencies are unused (no source imports org.springframework) and exist only so the declared dependency line matches Java 22+ support.
- The Gradle build is disabled (build.gradle renamed to build.gradle.hideme; ./gradlew is a documented option). It was raised to Gradle 9.9.4 + Java 25 source compatibility for coherence, but it is not the build that runs here and is unverified.
- maven-war-plugin 3.1.0 / maven-resources-plugin 3.2.0 were left as-is; no Java 25-related failure was reported for them.
