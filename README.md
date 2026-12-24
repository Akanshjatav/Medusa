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

- `MEDUSA_INSTANCE_ID` - a short name for this installation, `MEDUSA_PUBLIC_BASE_URL` - the address people open, like `https://medusa.example.com`
- `MEDUSA_DB_URL`, `MEDUSA_DB_USERNAME`, `MEDUSA_DB_PASSWORD`
- `MEDUSA_JWT_PRIVATE_KEY_FILE` (or `MEDUSA_JWT_PRIVATE_KEY`) - RSA key, one per instance, don't commit it
- `MEDUSA_WEBHOOK_KEY` - at least 32 characters, webhook secrets are encrypted with it (without it webhooks are off)
- `MEDUSA_TRANSFER_KEY` - at least 32 characters, signs configuration packages (without it export/import is off)

Keep the two keys and the JWT key with the backups, see [ops/RECOVERY.md](ops/RECOVERY.md).

Optional: `MEDUSA_ACCESS_TOKEN_LIFETIME` (default 15m), `MEDUSA_SERVER_PORT` (default 8080),
`MEDUSA_MANAGEMENT_PORT` (default 9091, health details and metrics, this machine only),
`MEDUSA_HTTP_MAX_BODY` (default 1MB), `MEDUSA_HTTP_MAX_IMPORT` (default 10MB, configuration imports).

Making the keys:

```
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out medusa-jwt.pem
openssl rand -base64 48
```

(run the second one twice, once per key)

## Going live

1. Create an empty PostgreSQL 18 database and a user for it. If MEDUSA starts before the database
   is up (after a reboot, say), it waits about 40 seconds for it.
2. Build: `.\mvnw.cmd package -DskipTests`, and in `medusa-web`: `npm ci` then `npx ng build`.
3. The first administrator: put a password (12 to 72 characters) on the first line of a file and
   start once with
   ```
   java -jar medusa-application-0.1.0-SNAPSHOT.jar --medusa.initial-admin.username=you --medusa.initial-admin.email=you@example.com --medusa.initial-admin.password-file=first-password.txt --medusa.initial-admin.organization-name="Your company" --medusa.initial-admin.organization-time-zone=Asia/Kolkata
   ```
   That makes your organization and you, and you choose a new password at the first login. Then
   delete the file and start without those settings. They're ignored once there's a user.
4. Web server: copy `medusa-web/dist/medusa-web/browser/` to the web folder and set `instanceName`
   in its `config.json` (it shows on the login page). [ops/nginx.conf](ops/nginx.conf) is an
   example nginx site with https, the safety headers and `/api` passed to MEDUSA. Start MEDUSA
   with `--server.address=127.0.0.1` so only nginx on the same machine can reach it.
5. In the app: turn on the modules you use under Modules, make roles for your staff under Roles
   (a fresh install only has Platform administrator), then add the people. Everyone you add
   chooses their own password at their first login. Purchase orders need a second person to
   approve, so have at least two.
6. Backups: schedule `ops/backup.sh` every night and copy the files off the server, see
   [ops/RECOVERY.md](ops/RECOVERY.md). System health under Administration shows how old the last
   one is.

## Project layout

- `medusa-contracts` - interfaces modules use to plug in
- `medusa-core` - platform stuff (auth, users, modules, settings, audit)
- `medusa-modules/` - business modules
- `medusa-application` - the Spring Boot app that puts it together
- `medusa-web` - Angular app
