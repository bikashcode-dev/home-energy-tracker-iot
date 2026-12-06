# Home Energy Tracker IoT

Home Energy Tracker IoT is a Java 21 and Spring Boot backend for collecting smart-device energy readings, processing them asynchronously, storing time-series data, and notifying users when configured consumption thresholds are exceeded.

## Project Status

| Component | Status | Description |
|---|---|---|
| User Service | Implemented | User CRUD, email validation on create, and alert-preference fields backed by MySQL/JPA. |
| Device Service | Implemented | Device CRUD and device-ID listing backed by MySQL/JPA. |
| Ingestion Service | Implemented | Accepts readings over HTTP and publishes usage events to Kafka. |
| Usage Service | Implemented | Consumes readings, writes to InfluxDB, periodically aggregates a rolling hour, looks up ownership/preferences, and publishes threshold alerts. |
| Alert Service | Implemented (basic email flow) | Consumes alert events, attempts email delivery, and records the send result in MySQL. |
| Data Simulator | Implemented | Provides continuous and parallel mock-data generation modes. |
| Local Infrastructure | Implemented for development | Docker Compose defines MySQL, Kafka, Kafka UI, InfluxDB, and Mailpit. |
| Frontend/UI | Not started | The repository currently contains backend services and monitoring tools. |

> **Scope note:** This is a local-development project, not a production-hardened deployment. Authentication/authorization, reliable retry and dead-letter policies, idempotency, alert deduplication, and production observability are not fully implemented.

## Architecture

```text
Mock or External Device
        |
        | HTTP POST
        v
Ingestion Service :8082
        |
        | Kafka: energy-usage-topic
        v
Usage Service :8084
        |
        +--> InfluxDB :8072
        |
        +--> Device Service :8083 --> MySQL
        |
        +--> User Service :8081 --> MySQL
        |
        | Kafka: energy-alerts
        v
Alert Service :8085

Kafka UI :8080
Kafka Broker :9094
MySQL :3307
InfluxDB :8072
Mailpit SMTP/UI :1025/:8025
```

The Alert Service listens on port `8085` according to its application
configuration. Port `8080` is mapped to Kafka UI by Docker Compose.

## Technology Stack

- Java 21
- Spring Boot
- Spring Data JPA and Hibernate
- Flyway
- Apache Kafka
- InfluxDB
- MySQL
- Docker Compose
- Maven
- Lombok

## Microservices

### User Service

- **Port:** `8081`
- **Storage:** MySQL via Spring Data JPA
- Provides user create, read, update, and delete operations.
- Supports email validation on create and alert preference/threshold fields.

#### Endpoints

```text
POST   /api/v1/user/create
GET    /api/v1/user/{id}
PUT    /api/v1/user/{id}
DELETE /api/v1/user/{id}
```

### Device Service

- **Port:** `8083`
- **Storage:** MySQL via Spring Data JPA
- Associates smart devices with users.
- Helps the Usage Service resolve a device owner or user.

#### Endpoints

```text
POST   /api/v1/device/create
GET    /api/v1/device/{id}
PUT    /api/v1/device/{id}
DELETE /api/v1/device/{id}
GET    /api/v1/device/ids
```

### Ingestion Service

- **Port:** `8082`
- Receives device usage data and publishes events to the `energy-usage-topic` Kafka topic.
- Generates mock usage data through continuous and parallel simulators.
- A successful HTTP response currently does not wait for Kafka publication confirmation.

#### Endpoint

```text
POST /api/v1/ingestion
```

#### Example Request

```json
{
  "deviceId": 1,
  "energyConsumption": 4.25,
  "timestamp": "2026-12-02T02:35:12Z"
}
```

### Usage Service

- **Port:** `8084`
- Consumes usage events from `energy-usage-topic`.
- Writes each event to the InfluxDB `energy_usage` measurement.
- Aggregates the previous hour of usage every 10 seconds (a rolling, overlapping window).
- Resolves the user from the device ID and checks the user's alert threshold.
- Publishes a threshold-exceeded event to `energy-alerts`.
- Device and user lookups are synchronous HTTP calls.
- Repeated evaluations of an overlapping window can publish repeated alerts; deduplication is a future improvement.

### Alert Service

- **Port:** `8085`
- Consumes `energy-alerts`, builds an email, and sends it via Spring Mail.
- Records email send success or failure in MySQL.
- Mailpit is provided for local SMTP testing. Push and in-app notification channels are not implemented.

## Kafka Topics

| Topic | Producer | Consumer | Purpose |
|---|---|---|---|
| `energy-usage-topic` | Ingestion Service | Usage Service | Raw energy usage events |
| `energy-alerts` | Usage Service | Alert Service | Threshold-exceeded alerts |

## Database Setup

MySQL runs on host port `3307` and uses the `home_energy_tracker` database.
The current services share this database; they do not yet implement strict
database-per-service isolation. User, device, and alert table migrations are
under the User Service resources:

Flyway migrations:

```text
V1__user_table.sql
V2__device_table.sql
V3__alert_table.sql
```

InfluxDB stores energy readings as points in the `energy_usage` measurement.
The Compose service reads its initial organization, bucket, token, username,
password, and retention settings from environment variables. Check each
service's `application.properties` and local profile configuration when
running the Spring applications: application-level settings must match the
local infrastructure. Never commit real credentials.

## Quick Start

### Requirements

- Docker Desktop
- Java 21
- Maven 3.9 or later, or the included Maven Wrapper
- Git

### 1. Configure Environment Variables

Docker Compose reads the `.env` file in the project root. Configure the required values:

```env
MYSQL_ROOT_PASSWORD=<mysql-password>
INFLUXDB_USERNAME=<username>
INFLUXDB_PASSWORD=<password>
INFLUXDB_ORG=<organization>
INFLUXDB_BUCKET=<bucket>
INFLUXDB_RETENTION=<retention>
INFLUXDB_TOKEN=<token>
```

Existing `.env` and `.env.*` files are ignored by Git. Do not commit real credentials.

### 2. Start Infrastructure

Run this command from the project root:

```bash
docker compose up -d
```

Check container status:

```bash
docker compose ps
```

### 3. Start the Spring Boot Services

Start each service in a separate terminal.

**User Service**

```bash
cd user-service/user-service
./mvnw spring-boot:run
```

**Device Service**

```bash
cd device-service
./mvnw spring-boot:run
```

**Ingestion Service**

```bash
cd ingestion-service/ingestion-service
./mvnw spring-boot:run
```

**Usage Service**

```bash
cd usage-service/usage-service
./mvnw spring-boot:run
```

**Alert Service**

```bash
cd alert-service
./mvnw spring-boot:run
```

On Windows PowerShell, use `mvnw.cmd` instead of `./mvnw`.

### Service URLs

| Tool or Service | Local address |
|---|---|
| MySQL | `localhost:3307` |
| Kafka external listener | `localhost:9094` |
| Kafka UI | `http://localhost:8080` |
| InfluxDB | `http://localhost:8072` |
| Alert Service | `http://localhost:8085` |
| Mailpit SMTP | `localhost:1025` |
| Mailpit inbox UI | `http://localhost:8025` |

### 4. Stop Infrastructure

Stop containers while preserving stored database data:

```bash
docker compose down
```

Remove containers and volumes:

```bash
docker compose down -v
```

## Data Simulator Modes

The ingestion service queries active device IDs and sends mock energy records.

| Mode | Property | Behavior |
|---|---|---|
| Continuous | `simulation.mode=continuous` | Sends configured requests at each interval. |
| Parallel | `simulation.mode=parallel` | Distributes requests across 10 worker threads. |

Parallel mode is enabled in the default configuration.

## Project Structure

```text
Home Energy Tracker/
├── docker-compose.yml
├── docker/
│   ├── mysql/
│   └── kafka/
├── user-service/
├── device-service/
├── ingestion-service/
├── usage-service/
└── alert-service/
```

## Future Development Roadmap

The following items are planned improvements, not claims about existing
functionality. Prioritize them based on the next feature or deployment goal.

### Reliability and Correctness

- Add event IDs and idempotent processing for usage and alert events.
- Deduplicate alerts across repeated rolling-window evaluations.
- Define energy units, threshold boundary behavior, and late/future timestamp policy.
- Configure bounded retries, timeouts, dead-letter handling, and safe replay for Kafka and HTTP dependencies.
- Define the ingestion API's acknowledgement behavior based on Kafka publication success.
- Add batch or cached ownership lookups to reduce synchronous per-device HTTP calls.

### API, Security, and Operations

- Add complete request validation, consistent error responses, pagination, and API documentation.
- Add authentication, authorization, TLS, least-privilege credentials, and production secret management.
- Add health/readiness checks, structured correlation IDs, metrics, tracing, and operational dashboards.
- Move local configuration into documented environment-based configuration and remove development-only defaults.
- Review data retention, personal-data handling, and service/database ownership boundaries.

### Product and Delivery

- Add integration and end-to-end tests for Kafka, MySQL, InfluxDB, and email delivery.
- Add Docker images and deployment configuration for the Spring Boot services.
- Add a frontend dashboard for devices, readings, and alert preferences.
- Consider additional notification channels such as push or in-app alerts.
- Consider daily/monthly reports and household or multi-tenant support.
