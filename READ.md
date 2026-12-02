# Home Energy Tracker IoT

Smart home devices ke energy usage ko collect, process, store aur threshold ke basis par alert publish karne ke liye bana hua **Spring Boot microservices project** hai.

## Project Abhi Tak Kaha Tak Bana Hai

| Component | Status | Details |
|---|---|---|
| User Service | Completed | User create, read, update, delete; MySQL + Flyway |
| Device Service | Completed | Device create, read, update, delete aur device ID list |
| Ingestion Service | Completed | Energy data REST API aur Kafka producer |
| Usage Service | Mostly completed | Kafka consumer, InfluxDB storage, 1-hour aggregation, threshold check |
| Alert Service | In progress | Alert event model aur Kafka configuration hai, consumer/notification logic abhi add karni hai |
| Data Simulator | Completed | Continuous aur parallel mock-data simulation available |
| Docker Infrastructure | Completed | MySQL, Kafka, Kafka UI aur InfluxDB |
| Frontend/UI | Not started | Abhi sirf backend services aur monitoring tools hain |

> **Known gap:** Usage Service alert event publish karta hai, lekin Alert Service mein abhi Kafka listener/notification consumer implement nahi hai.

## Architecture

```text
Mock / External Device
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
        +--> Device Service :8083  --> MySQL
        |
        +--> User Service :8081    --> MySQL
        |
        | Kafka: energy-alerts
        v
Alert Service :8080  (consumer pending)

Kafka UI :8080
Kafka Broker :9094
MySQL :3307
```

## Tech Stack

- Java 21
- Spring Boot 4.1.2
- Spring Data JPA / Hibernate
- Flyway
- Apache Kafka
- InfluxDB 2.10.1
- MySQL 8.4
- Docker Compose
- Maven
- Lombok

## Microservices

### 1. User Service

- **Port:** `8081`
- **Database:** MySQL
- Users ke create, get, update aur delete operations provide karta hai.
- Email validation aur alerting threshold configuration support karta hai.

**Main endpoints**

```text
POST   /api/v1/user/create
GET    /api/v1/user/{id}
PUT    /api/v1/user/{id}
DELETE /api/v1/user/{id}
```

### 2. Device Service

- **Port:** `8083`
- **Database:** MySQL
- Smart devices ko user ke saath associate karta hai.
- Usage Service ko device ka owner/user resolve karne ke liye help karta hai.

**Main endpoints**

```text
POST   /api/v1/device/create
GET    /api/v1/device/{id}
PUT    /api/v1/device/{id}
DELETE /api/v1/device/{id}
GET    /api/v1/device/ids
```

### 3. Ingestion Service

- **Port:** `8082`
- Device usage data receive karta hai aur `energy-usage-topic` Kafka topic par event publish karta hai.
- Continuous aur parallel data simulators ke through mock usage generate karta hai.

**Endpoint**

```text
POST /api/v1/ingestion
```

**Request body**

```json
{
  "deviceId": 1,
  "energyConsumption": 4.25,
  "timestamp": "2026-12-02T02:35:12Z"
}
```

### 4. Usage Service

- **Port:** `8084`
- `energy-usage-topic` se usage events consume karta hai.
- Har event ko InfluxDB ke `energy_usage` measurement mein writes karta hai.
- Har 10 seconds par pichle 1 hour ka data aggregate karta hai.
- Device ID se user ID resolve karta hai aur user ka alert threshold check karta hai.
- Threshold exceed hone par `energy-alerts` topic par alert event publish karta hai.

### 5. Alert Service

- **Port:** `8080`
- Alert event ke liye configuration aur event model present hai.
- Kafka listener aur email/push notification implementation baaki hai.

## Kafka Topics

| Topic | Producer | Consumer | Purpose |
|---|---|---|---|
| `energy-usage-topic` | Ingestion Service | Usage Service | Raw energy usage events |
| `energy-alerts` | Usage Service | Alert Service | Threshold exceeded alerts |

## Database Setup

MySQL port `3307` par, database `home_energy_tracker` par run hota hai.

Flyway migrations:

```text
V1__user_table.sql
V2__device_table.sql
```

InfluxDB organization, bucket, token aur credentials environment variables se configure hoti hain.

## Quick Start

### 1. Requirements

- Docker Desktop
- Java 21
- Maven 3.9+ ya included Maven Wrapper
- Git

### 2. Environment variables

Docker Compose project root ke `.env` file ko use karta hai. Required values:

```env
MYSQL_ROOT_PASSWORD=<mysql-password>
INFLUXDB_USERNAME=<username>
INFLUXDB_PASSWORD=<password>
INFLUXDB_ORG=<organization>
INFLUXDB_BUCKET=<bucket>
INFLUXDB_RETENTION=<retention>
INFLUXDB_TOKEN=<token>
```

Existing `.env` aur `.env.*` files Git se ignore hain. Real credentials file mein commit mat karein.

### 3. Infrastructure start karein

Project root mein run karein:

```bash
docker compose up -d
```

Infrastructure status:

```bash
docker compose ps
```

Services aur tools:

| Tool/Service | URL |
|---|---|
| MySQL | `localhost:3307` |
| Kafka External Listener | `localhost:9094` |
| Kafka UI | `http://localhost:8080` |
| InfluxDB | `http://localhost:8072` |

### 4. Spring Boot services start karein

Har service ko separate terminal mein start karein:

```bash
cd user-service/user-service
./mvnw spring-boot:run
```

```bash
cd device-service
./mvnw spring-boot:run
```

```bash
cd ingestion-service/ingestion-service
./mvnw spring-boot:run
```

```bash
cd usage-service/usage-service
./mvnw spring-boot:run
```

```bash
cd alert-service
./mvnw spring-boot:run
```

Windows PowerShell mein wrapper ke liye `mvnw.cmd` use kar sakte hain.

### 5. Infrastructure stop karein

```bash
docker compose down
```

Database aur InfluxDB ka stored data preserve karne ke liye:

```bash
docker compose down
```

Volumes aur data remove karne ke liye:

```bash
docker compose down -v
```

## Data Simulator Modes

Ingestion service default mein active-device IDs ko query karke mock energy records bhejti hai.

| Mode | Property | Behavior |
|---|---|---|
| Continuous | `simulation.mode=continuous` | Har interval par configured requests bhejta hai |
| Parallel | `simulation.mode=parallel` | 10 worker threads mein requests distribute karta hai |

Default configuration mein parallel mode enabled hai.

## Project Structure

```text
Home Eneragy Tracking/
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

- Alert Service mein Kafka listener aur alert delivery implement karna
- Email, push ya in-app notification channel add karna
- Usage Service aur APIs ke integration tests add karna
- API response, pagination aur error handling improve karna
- Services ko Docker containers mein package aur run karna
- Frontend dashboard banana
- `emergyConsumed` typo ko `energyConsumed` mein correct karna
- Local profile/configuration placeholders ko environment-based configuration mein improve karna
- Kafka UI aur Alert Service ke same port (`8080`) conflict resolve karna
