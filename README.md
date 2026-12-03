# Home Energy Tracker IoT

Home Energy Tracker is a Spring Boot microservices project that collects smart-device energy usage, publishes usage events through Apache Kafka, stores measurements in InfluxDB, and creates threshold-based alerts.

## Project Status

| Component | Status | Description |
|---|---|---|
| User Service | Completed | Creates, reads, updates, and deletes users. Uses MySQL and Flyway. |
| Device Service | Completed | Creates, reads, updates, and deletes devices and exposes device IDs. |
| Ingestion Service | Completed | Provides a REST API and publishes usage events to Kafka. |
| Usage Service | Mostly completed | Consumes usage events, stores data in InfluxDB, performs hourly aggregation, checks thresholds, and publishes alerts. |
| Alert Service | In progress | Includes the alert event model and Kafka configuration, but the listener and notification delivery are not implemented yet. |
| Data Simulator | Completed | Supports continuous and parallel mock-data simulation. |
| Docker Infrastructure | Completed | Includes MySQL, Kafka, Kafka UI, and InfluxDB. |
| Frontend/UI | Not started | The repository currently contains backend services and monitoring tools. |

> **Known gap:** The Usage Service publishes alert events, but the Alert Service does not yet consume them or deliver notifications.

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
Alert Service :8080

Kafka UI :8080
Kafka Broker :9094
MySQL :3307
InfluxDB :8072
```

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
- **Database:** MySQL
- Provides user create, read, update, and delete operations.
- Supports email validation and alert-threshold configuration.

#### Endpoints

```text
POST   /api/v1/user/create
GET    /api/v1/user/{id}
PUT    /api/v1/user/{id}
DELETE /api/v1/user/{id}
```

### Device Service

- **Port:** `8083`
- **Database:** MySQL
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
- Aggregates the previous hour of usage every 10 seconds.
- Resolves the user from the device ID and checks the user's alert threshold.
- Publishes a threshold-exceeded event to `energy-alerts`.

### Alert Service

- **Port:** `8080`
- Contains the alert event model and Kafka configuration.
- Kafka consumer and email, push, or in-app notification delivery remain to be implemented.

## Kafka Topics

| Topic | Producer | Consumer | Purpose |
|---|---|---|---|
| `energy-usage-topic` | Ingestion Service | Usage Service | Raw energy usage events |
| `energy-alerts` | Usage Service | Alert Service | Threshold-exceeded alerts |

## Database Setup

MySQL runs on port `3307` and uses the `home_energy_tracker` database.

Flyway migrations:

```text
V1__user_table.sql
V2__device_table.sql
V3__alert_table.sql
```

InfluxDB organization, bucket, token, username, password, and retention settings are configured through environment variables.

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

| Tool or Service | URL |
|---|---|
| MySQL | `localhost:3307` |
| Kafka external listener | `localhost:9094` |
| Kafka UI | `http://localhost:8080` |
| InfluxDB | `http://localhost:8072` |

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

## Remaining Work

- Implement the Alert Service Kafka listener and alert delivery.
- Add email, push, or in-app notification channels.
- Add integration tests for the Usage Service and APIs.
- Improve API responses, pagination, and error handling.
- Package and run all services as Docker containers.
- Build a frontend dashboard.
- Correct the `emergyConsumed` typo to `energyConsumed`.
- Replace local configuration placeholders with environment-based configuration.
- Resolve the port conflict between Kafka UI and Alert Service.
