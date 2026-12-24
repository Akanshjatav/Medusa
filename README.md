# Medusa

A modular platform I'm building for inventory and supply chain stuff. Right now it's the base:
login, users and roles, organizations, and a module system where each business module
(warehouse, inventory, etc.) plugs in on its own and can be turned on/off. There's a small
sample module to show how a module works.

Backend is Spring Boot (Java 21) + PostgreSQL, frontend is Angular.

## Running it

You need JDK 21, Node 24 and Docker Desktop. Maven comes with the repo (`mvnw`).

Start the database:

```
docker compose up -d
```

(it runs on port 5433, not 5432)

Backend - in IntelliJ run **MedusaApplication (dev)**, or:

```
.\mvnw.cmd package
java -jar medusa-application\target\medusa-application-0.1.0-SNAPSHOT.jar --spring.profiles.active=dev
```

Frontend:

```
cd medusa-web
npm ci
npm start
```

Then open http://localhost:4200 and log in with `admin` / `medusa_dev_admin` (dev only).

Swagger is at http://localhost:8080/swagger-ui.html when running with the dev profile.

## Tests

```
.\mvnw.cmd verify
cd medusa-web; npm test -- --watch=false
```

The `*IT` tests need Docker (Testcontainers), otherwise they get skipped.

## Config

Outside dev these have to be set as env variables:

- `MEDUSA_INSTANCE_ID`, `MEDUSA_PUBLIC_BASE_URL`
- `MEDUSA_DB_URL`, `MEDUSA_DB_USERNAME`, `MEDUSA_DB_PASSWORD`
- `MEDUSA_JWT_PRIVATE_KEY_FILE` (or `MEDUSA_JWT_PRIVATE_KEY`) - RSA key, one per instance, don't commit it

Optional: `MEDUSA_ACCESS_TOKEN_LIFETIME` (default 15m), `MEDUSA_SERVER_PORT` (default 8080),
`MEDUSA_MANAGEMENT_PORT` (default 9091, health details and metrics, this machine only).

Backups, restore and monitoring: see [ops/RECOVERY.md](ops/RECOVERY.md).

Making a key:

```
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out medusa-jwt.pem
```

## Project layout

- `medusa-contracts` - interfaces modules use to plug in
- `medusa-core` - platform stuff (auth, users, modules, settings, audit)
- `medusa-modules/` - business modules
- `medusa-application` - the Spring Boot app that puts it together
- `medusa-web` - Angular app
