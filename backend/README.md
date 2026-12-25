# Fleet Intelligence Platform — Backend Foundation

Spring Boot backend foundation for the Cloud-Native Fleet Intelligence and Logistics Management Platform (Phase 2 — Batch 1).

## Prerequisites

- **Java 21** (OpenJDK 21 LTS or equivalent)
- **Apache Maven 3.9+** (must be installed and available on `PATH` as `mvn`)
- **PostgreSQL 17** (or compatible PostgreSQL 15+ instance)
- **Docker** *(optional, required to execute Testcontainers PostgreSQL integration tests)*

## PostgreSQL Setup

Create a local database before running the backend:

```sql
CREATE DATABASE fleet_intelligence;
```

Flyway runs automatically on startup and executes `src/main/resources/db/migration/V1__create_users_table.sql` to create the `users` table with constraints and indexes.

## Local Configuration (Everyday Development)

For everyday local development against PostgreSQL:

1. Copy `config/application-local.properties.example` to `config/application-local.properties`.
2. Replace the placeholder values with your local PostgreSQL and initial Fleet Manager credentials.
3. `config/application-local.properties` is excluded in `backend/.gitignore` and must never be committed or copied into production JARs or container images.

Spring Boot imports this external file natively via:

```yaml
spring:
  config:
    import: optional:file:./config/application-local.properties
```

Because the import is relative to the working directory, start the backend from the `backend/` directory:

```powershell
cd backend
mvn spring-boot:run
```

## Required Environment Variables (Docker / Kubernetes / Production)

In deployed environments, supply credentials through deployment environment variables or secrets rather than a local properties file. **OS environment variables always override values defined in `config/application-local.properties`.**

Copy `.env.example` as a reference for the required variable names (do **not** commit `.env` files or secrets):

| Variable | Description | Example |
|---|---|---|
| `DB_HOST` | PostgreSQL host | `localhost` |
| `DB_PORT` | PostgreSQL port | `5432` |
| `DB_NAME` | Database name | `fleet_intelligence` |
| `DB_USERNAME` | Database username | `postgres` |
| `DB_PASSWORD` | Database password (no hardcoded default) | *(your local password)* |
| `INITIAL_MANAGER_EMAIL` | Email for first-time Fleet Manager bootstrap | `manager@fleetapp.local` |
| `INITIAL_MANAGER_PASSWORD` | Password for first-time bootstrap (min 8 chars, max 72 UTF-8 bytes, never logged) | *(your chosen password)* |

## How to Run the Backend

**Using `config/application-local.properties` (from `backend/`):**
```powershell
mvn spring-boot:run
```

**Using explicit environment variables (from `backend/`):**
```powershell
$env:DB_HOST="localhost"
$env:DB_PORT="5432"
$env:DB_NAME="fleet_intelligence"
$env:DB_USERNAME="postgres"
$env:DB_PASSWORD="your_local_password"
$env:INITIAL_MANAGER_EMAIL="manager@fleetapp.local"
$env:INITIAL_MANAGER_PASSWORD="your_chosen_password"

mvn spring-boot:run
```

The backend listens on port `8080`.

Verify health:

```powershell
curl http://localhost:8080/api/health
```

Expected response:

```json
{
  "status": "UP",
  "service": "fleet-intelligence-backend",
  "timestamp": "2026-12-24T..."
}
```

## Initial Fleet Manager Bootstrap

On startup, `ManagerBootstrapRunner` executes after Flyway migrations complete:

1. Checks whether the configured `INITIAL_MANAGER_EMAIL` already exists (case-insensitive) in `users`.
   - If `INITIAL_MANAGER_EMAIL` is blank but a `MANAGER` row already exists, bootstrap is skipped.
   - If `INITIAL_MANAGER_EMAIL` is blank and no `MANAGER` exists, startup fails with an explicit error.
2. If the account already exists, startup skips creation without creating a duplicate or resetting the password.
3. If the account does not exist, email format and password (non-blank, minimum 8 characters, maximum 72 UTF-8 bytes to prevent silent BCrypt truncation) are validated. Missing or invalid values fail startup immediately.
4. The password is hashed with BCrypt and stored with `role = MANAGER` and `enabled = true`. Plaintext passwords are never logged.
5. Concurrent first-time creation races are protected by PostgreSQL unique constraints (`uq_users_email` and `idx_users_email_lower`) and handled safely via `DataIntegrityViolationException`.

## Running Tests

From the `backend/` directory:

```powershell
mvn clean test
```

`maven-surefire-plugin` sets `api.version=1.44` for test execution so Testcontainers `1.20.5` runs cleanly against Docker Engine 29.x.

Included test suites:
- `ManagerBootstrapRunnerTest` — Unit tests covering initial Manager creation, BCrypt hashing, duplicate prevention, non-reset of existing password, missing/invalid credentials, 72 UTF-8 byte BCrypt limit, and concurrent insert race handling.
- `HealthControllerTest` — Web MVC slice test verifying `GET /api/health` returns `200 OK` without exposing sensitive fields and denies unconfigured routes.
- `FleetIntelligenceApplicationTests` — Spring Boot + Testcontainers PostgreSQL integration tests verifying Flyway migration, full context startup, BCrypt persistence, and idempotent re-run behaviour (`disabledWithoutDocker = true`).

## Scope Notes

This batch does **not** implement login/logout endpoints, JWTs, sessions, driver/vehicle/trip modules, GPS ingestion, geofences, reports, Docker/Kubernetes configs, or frontend changes.
