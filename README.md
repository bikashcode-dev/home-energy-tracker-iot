# Home Energy Tracker IoT

A Java and Spring Boot backend that collects smart-device energy readings, processes them through an event-driven pipeline, stores usage data, and sends alerts when consumption crosses a configured limit.

The project also includes an AI-powered insight service that summarizes recent usage and suggests ways to save energy.

## What It Does

- Registers users and their connected devices
- Accepts energy readings from devices or a built-in data simulator
- Streams readings through Apache Kafka
- Stores time-series usage data in InfluxDB
- Checks recent consumption against user-defined alert thresholds
- Sends threshold alerts through email
- Uses Spring AI and Ollama to generate energy summaries and saving tips
- Provides a Kafka UI and Mailpit for local monitoring and email testing

## Architecture

```text
Device or Data Simulator
          |
          | HTTP
          v
   Ingestion Service
          |
          | Kafka: energy-usage-topic
          v
      Usage Service
       /       \
      v         v
  InfluxDB      Device/User Services
      \          /
       v        v
      Threshold Alert
          |
          | Kafka: energy-alerts
          v
      Alert Service --> Email

Usage Service --> Insight Service --> Ollama AI --> Energy Insights

Client --> API Gateway (:8090) --> User Service (:8081)
```

## Services

| Service | Responsibility |
|---|---|
| **API Gateway** | Routes `/api/v1/user/**` requests to the User Service |
| **User Service** | Creates and manages users, email addresses, and alert preferences |
| **Device Service** | Connects devices to users and provides device records |
| **Ingestion Service** | Receives usage readings and publishes them to Kafka |
| **Usage Service** | Processes readings, stores usage history, and evaluates alert thresholds |
| **Alert Service** | Sends email alerts and records delivery results |
| **Insight Service** | Creates usage summaries and saving recommendations with a local AI model |

## Technology

- Java 21
- Spring Boot
- Spring Data JPA
- Flyway
- Apache Kafka
- MySQL
- InfluxDB
- Spring AI
- Ollama
- Docker Compose
- Maven

## Current Features

### User and Device Management

- Create, read, update, and delete users
- Store alert thresholds and email preferences
- Create, read, update, and delete devices
- Associate devices with users

### API Gateway

- Runs on port `8090` and forwards `/api/v1/user/**` requests to the User Service
- Uses `USER_SERVICE_URL` to configure the User Service address; defaults to `http://localhost:8081`
- Exposes Spring Boot Actuator health, info, and metrics endpoints

### Energy Data Processing

- Receive readings through a REST API
- Publish readings to Kafka asynchronously
- Store readings in InfluxDB
- Aggregate recent usage for a selected time range
- Compare device usage with the user's configured threshold

### Alerts

- Publish threshold-exceeded events to Kafka
- Build and send email notifications
- Preview emails with Mailpit
- Store basic email delivery results
- Emergency email for fire alrams

### AI Insights

- Generate an overview of a user's recent energy consumption
- Highlight total consumption and usage patterns
- Recommend 3-5 practical ways to reduce energy use
- Fall back to built-in text if the local AI model is unavailable

## Project Structure

```text
home-energy-tracker-iot/
├── api-gateway/
├── user-service/
├── device-service/
├── ingestion-service/
├── usage-service/
├── alert-service/
├── insight-service/
├── docker/                 # Infrastructure configuration
├── docker-compose.yml      # MySQL, Kafka, InfluxDB, and Mailpit
└── README.md
```

## Running the Project

### Requirements

- Java 21
- Maven 3.9 or newer
- Docker Desktop
- Ollama

### 1. Configure Environment Variables

Create a `.env` file in the project root:

```env
MYSQL_ROOT_PASSWORD=your_mysql_password
INFLUXDB_USERNAME=your_influx_username
INFLUXDB_PASSWORD=your_influx_password
INFLUXDB_ORG=your_organization
INFLUXDB_BUCKET=energy_usage
INFLUXDB_RETENTION=30d
INFLUXDB_TOKEN=your_influx_token
```

Keep real credentials out of Git.

### 2. Start the Infrastructure

```bash
docker compose up -d
```

This starts MySQL, Kafka, Kafka UI, InfluxDB, and Mailpit.

### 3. Start Ollama

```bash
ollama pull qwen2.5-coder:3b
ollama serve
```

The default model is configured in `insight-service/src/main/resources/application.properties`.

### 4. Start the Spring Boot Services

Open a separate terminal for each service:

```bash
cd user-service/user-service && ./mvnw spring-boot:run
cd api-gateway && ./mvnw spring-boot:run
cd device-service && ./mvnw spring-boot:run
cd ingestion-service/ingestion-service && ./mvnw spring-boot:run
cd usage-service/usage-service && ./mvnw spring-boot:run
cd alert-service && ./mvnw spring-boot:run
cd insight-service && ./mvnw spring-boot:run
```

On Windows, replace `./mvnw` with `mvnw.cmd`.

## Service and Tool URLs

| Tool or Service | Address |
|---|---|
| Kafka UI | http://localhost:8080 |
| InfluxDB | http://localhost:8072 |
| Mailpit Inbox | http://localhost:8025 |
| Ollama API | http://localhost:11434 |
| User Service | http://localhost:8081 |
| Ingestion Service | http://localhost:8082 |
| Device Service | http://localhost:8083 |
| Usage Service | http://localhost:8084 |
| Alert Service | http://localhost:8085 |
| Insight Service | http://localhost:8086 |
| MySQL | localhost:3307 |
| API Gateway | http://localhost:8090 |

The gateway currently routes User Service requests. For example, send user API calls to
`http://localhost:8090/api/v1/user/...`; set `USER_SERVICE_URL` if the User Service is
running at a different address. The gateway's Actuator endpoints are available under
`http://localhost:8090/actuator/` (health, info, and metrics).

## Example API Requests

### Submit an Energy Reading

```http
POST http://localhost:8082/api/v1/ingestion
Content-Type: application/json

{
  "deviceId": 1,
  "energyConsumption": 4.25,
  "timestamp": "2026-12-02T02:35:12Z"
}
```

### Get Usage for the Last Seven Days

```http
GET http://localhost:8084/api/v1/usage/1?days=7
```

### Get an AI Energy Overview

```http
GET http://localhost:8086/api/v1/insight/overview/1
```

### Get AI Saving Tips

```http
GET http://localhost:8086/api/v1/insight/saving-tips/1
```

## Data Simulator

The ingestion service can generate mock readings for testing:

| Mode | Behavior |
|---|---|
| Continuous | Sends readings at a configured interval |
| Parallel | Sends readings through multiple worker threads |

The parallel mode is enabled in the default configuration.

## Kafka Topics

| Topic | Producer | Consumer |
|---|---|---|
| `energy-usage-topic` | Ingestion Service | Usage Service |
| `energy-alerts` | Usage Service | Alert Service |

## Main Areas for Future Work

- Add authentication and authorization
- Add integration and end-to-end tests
- Improve alert deduplication and event delivery reliability
- Add API validation, pagination, and API documentation
- Add health checks, metrics, tracing, and dashboards
- Add a web dashboard for devices and usage history
- Add support for push notifications and reports
