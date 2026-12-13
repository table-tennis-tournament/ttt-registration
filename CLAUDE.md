# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Spring Boot 4.2 application for table tennis tournament registration and report generation. Written in Kotlin, uses JDBC for data access, Thymeleaf for templating, and Flying Saucer for PDF generation.

## Prerequisites

- Java 21
- Maven 3.9 or higher

## Common Commands

### Build and Test
```bash
# Build project
mvn clean package

# Run unit tests (surefire)
mvn test

# Run unit + integration tests (*IT classes via failsafe; ReportingControllerIT needs Docker for Testcontainers)
mvn verify

# Run single test class
mvn test -Dtest=GetReportScenarioTest

# Run single test method
mvn test -Dtest=GetReportScenarioTest#"Assert sunday report created and loaded"

# Skip tests during build
mvn clean package -DskipTests
```

### Running the Application
```bash
# Run with Maven
mvn spring-boot:run

# Run with local profile (uses Docker Compose MariaDB)
mvn spring-boot:run -Dspring-boot.run.profiles=local

# Run with production profile (requires MariaDB)
mvn spring-boot:run -Dspring-boot.run.profiles=default

# Run with test profile (uses H2 in-memory database)
mvn spring-boot:run -Dspring-boot.run.profiles=test
```

### Local Development with Docker Compose
The project includes Docker Compose support for local development with MariaDB:

```bash
# Start MariaDB with Docker Compose (manual)
docker compose up -d

# Run application with local profile (auto-starts Docker Compose)
mvn spring-boot:run -Dspring-boot.run.profiles=local

# Stop Docker Compose
docker compose down
```

**IntelliJ IDEA Setup:**
1. Open Run/Debug Configurations
2. Add new Spring Boot configuration
3. Set Main class: `com.tt.tournament.TttRegistrationApplicationKt`
4. Set Active profiles: `local`
5. Spring Boot will automatically start/stop Docker Compose when running

**Docker Compose Configuration:**
- Database: `ttvettlingen24`
- Username: `ttt`
- Password: `ttt`
- Port: `3306`
- Schema is created by Flyway on application startup (no init scripts)
- Local profile creates the user `admin` / `password` on the empty database

### Docker
```bash
# Build Docker image
docker build -t ttt-registration .

# Run container
docker run -p 8080:8080 ttt-registration

# Build and push to DockerHub (automated via GitHub Actions)
```

## Architecture

### Three-Layer Architecture
```
Web/REST Controllers (infrastructure/web, infrastructure/rest)
    ↓
Services (infrastructure/report)
    ↓
Repositories (infrastructure/db)
    ↓
Database (MariaDB/H2)
```

### Key Packages
- `infrastructure/db/` - Data access layer using Spring JdbcClient (not JPA)
- `infrastructure/rest/` - REST API endpoints for report generation
- `infrastructure/web/` - Thymeleaf web controllers
- `infrastructure/report/` - Business logic for PDF generation

### Data Access Pattern
This project uses **raw JDBC with JdbcClient**, not JPA/Hibernate:
- Manual SQL queries in `PlayerRepository`
- Custom ResultSet mapping to Kotlin data classes
- In-memory aggregation of many-to-many relationships (Player ↔ Discipline)

### Database Profiles
- **Production**: MariaDB (`application.yaml`) - requires credentials via environment variables
- **Test**: H2 in-memory (`application-test.yaml`) - schema and test data via Flyway

### Schema Migrations (Flyway)
- Migrations live in `src/main/resources/db/migration/` (`V1__initial_schema.sql` holds all 32 tables)
- Never edit an applied migration; add a new `V2__...sql` instead
- Test data is a test-only migration: `src/test/resources/db/testdata/V1_1__test_data.sql`
- On an empty `users` table, `AdminUserInitializer` creates `admin` from `ADMIN_PASSWORD` (startup fails if unset)

## Report Generation Flow

1. REST endpoint triggers report generation (`/sunday-report`, `/saturday-report`, `/player-lists`)
2. `ReportService` queries `PlayerRepository` for player data
3. For each player/discipline, Thymeleaf renders HTML from templates:
   - `receipt.html` - Individual player receipts with pricing
   - `list.html` - Player lists grouped by discipline
4. Flying Saucer converts HTML to multi-page PDF
5. PDF written to `${user.home}` directory with hardcoded filename

**Important**: PDF output location is hardcoded to user home directory, not configurable.

## Domain Models

### Player (data class)
- Represents tournament participant
- Contains mutable `disciplines: List<Discipline>`
- Aggregated from multiple database rows (one per discipline enrollment)

### Discipline (data class)
- Represents tournament event type
- Contains pricing and payment status (`paid: 0 or 1`)
- Filtered by the weekday of `Type_StartTime` (Saturday / Sunday); only singles (`Type_Kind = 1`) are printed

### Many-to-Many Relationship
```
Player (1) ←→ (M) typeperplayer (M) ←→ (1) Discipline
```

Aggregation happens in-memory via HashMap deduplication in repository layer.

## Testing

### Test Configuration
Tests use `@ActiveProfiles("test")`:
- H2 in-memory database in MySQL compatibility mode
- Flyway applies `db/migration` plus `db/testdata` (test data incl. user `admin` / `password`)
- `ReportingControllerIT` runs the same migrations against MariaDB via Testcontainers

### Test Types
- **Integration Tests**: Full Spring Boot context with TestRestTemplate
  - `GetReportScenarioTest` - REST API endpoints
  - `GetIndexTest` - Web controller (Java test)
- **Unit Tests**: Not present (repository methods test against real database)

### Running Tests
Tests require H2 database initialization. Always run via Maven to ensure proper Spring context loading.

## Kotlin-Specific Details

### Spring Kotlin Configuration
- `kotlin-maven-allopen` plugin enables Spring proxying of final classes
- Source directory: `src/main/kotlin` (not `src/main/java`)
- Kotlin stdlib and reflection dependencies included

### Kotlin Features Used
- Data classes for domain models (`Player`, `Discipline`)
- String interpolation in templates
- Named parameters and default values
- Extension functions (`Player.addDisciplines()`, `Player.name()`)

## PDF Generation Details

### Template System
- Thymeleaf templates in `resources/templates/`
- New `TemplateEngine` instance created per render (no caching)
- Base64-encoded images embedded directly in templates (tournament logo, checkmark icons)

### Template Variables
**receipt.html**:
- `base64Image` - Tournament logo
- `checkIcon` - Payment status indicator
- `player` - Player object with name, club, disciplines
- `sum` - Total price across all disciplines
- `allPaid` - Boolean for payment completion

**list.html**:
- `disciplineName` - Name of discipline
- `players` - List of players in that discipline
- Pre-prints 20 empty rows for manual additions

### Hardcoded Values
- Tournament name: "52. Albgauturnier" (in templates)
- PDF output directory: `System.getProperty("user.home")`
- Filenames: `quittungen_sonntag.pdf`, `quittungen_samstag.pdf`, `spielerlisten.pdf`

## Important Patterns

### ResultSet Mapping
Repository methods use custom `mapToPlayer()` function to transform JDBC ResultSet into domain objects. Each row contains duplicate player data with different discipline - deduplication happens post-query.

### Service Transaction Boundaries
Services are `@Service` annotated but don't use `@Transactional`. Read-only operations don't require transactions in current implementation.

### REST Endpoint Design
All endpoints return `void` - side effect is PDF file creation on filesystem. No streaming, no response body, just HTTP 200 on success.

## Docker Multi-Stage Build

### Build Stage
- Base: `maven:3.9-eclipse-temurin-21-alpine`
- Downloads dependencies (cached layer)
- Builds and explodes JAR into layers

### Runtime Stage
- Base: `eclipse-temurin:21-jre-alpine` (smaller image)
- Non-root user: `spring:spring`
- Exposes port 8080
- Entry point: `com.tt.tournament.TttRegistrationApplicationKt`

## CI/CD Pipeline

GitHub Actions workflow (`.github/workflows/build-and-docker.yml`):
1. **build-and-test**: Maven build and test suite
2. **build-docker-image**: Multi-platform Docker build (amd64, arm64) and push to DockerHub

**Secrets Required**:
- `DOCKERHUB_USERNAME`
- `DOCKERHUB_TOKEN`

**Trigger Branches**: `main` (plus PRs to main)

## Database Schema Notes

### Key Tables
- `player` - Player master data (Play_ID, Play_FirstName, Play_LastName, Play_Club_ID)
- `club` - Club information (Club_ID, Club_Name, Club_AdresseOrt)
- `type` - Discipline/event types (Type_ID, Type_Name, Type_StartGebuehr)
- `typeperplayer` - Many-to-many enrollment (typl_play_id, typl_type_id, typl_paid)

### SQL Query Pattern
Queries use old-style comma joins with WHERE clauses rather than explicit JOINs:
```sql
FROM typeperplayer tp, player P, type t, club c
WHERE tp.typl_play_id = P.Play_ID
AND t.Type_ID = tp.typl_type_id
AND c.Club_ID = P.Play_Club_ID
```

### Saturday vs Sunday Logic
- A discipline belongs to the day its `Type_StartTime` falls on (Saturday / Sunday)
- Receipts and player lists only include singles: `Type_Kind = 1` (doubles are `2`)
- The click-tt import sets `Type_Kind`, `Type_StartGebuehr` and `Type_StartTime` from the export
  (`type`, `entry-fee`, `start-date`); on re-import it only fills values that are still missing
- `Type_ID` says nothing about the day: imported types are numbered in import order
- A report with no players returns a one-page "Keine Anmeldungen" PDF, never an empty body

This is a business rule encoded in repository queries, not database constraints.
- Always write tests before you start implementing. Do a TDD approach
- Write the test in BDD given when then format. Use the `` functionality from kotlin for method naming
- Always add tests for happy and unhappy paths to verify functionality.

## Production Deployment

See `deploy/README.md`: Docker Compose stack (Caddy HTTPS → app → MariaDB) on a VPS, releases via
GitHub Releases (`v1.2.0` → image `holzleube/ttt-registration:1.2.0`), backups every 5 h to Google Drive.
