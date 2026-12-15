# MEDUSA

Modular Enterprise Distribution, Unified Supply Chain and Administration: a modular platform foundation for future inventory and supply-chain modules.

**Status:** V1 is complete. V2 Phase 0 (review and planning) is complete. You can log in and manage users, modules and module settings in the browser. The sample module is installed and starts turned off. See [docs/DEVELOPMENT_PROGRESS.md](docs/DEVELOPMENT_PROGRESS.md).

## Layout

| Path | Purpose |
| --- | --- |
| `medusa-contracts` | Public platform contracts. Depends on nothing else in MEDUSA. |
| `medusa-core` | Shared platform infrastructure and the core database migrations. |
| `medusa-modules/medusa-sample` | A small example of a business module. |
| `medusa-application` | The executable Spring Boot app. Composes modules and runs migrations. |
| `medusa-web` | Angular frontend. |
| `docs/prompts` | The specifications this project is built from. |

## Requirements

- JDK 21 or newer
- Node 24 (`medusa-web/.nvmrc` has the exact version)
- Docker Desktop, for PostgreSQL and the integration tests

Maven does not need installing; use the included wrapper, `mvnw.cmd`.

## Run it locally

All commands are for PowerShell, from the project root.

**1. Start PostgreSQL**

```powershell
docker compose up -d
```

The database listens on port **5433**, so it can run next to a PostgreSQL already using 5432.

**2. Start the backend**

In IntelliJ: open the project root, set the project SDK to JDK 21, and run **MedusaApplication (dev)**.

From a terminal:

```powershell
.\mvnw.cmd package
java -jar medusa-application\target\medusa-application-0.1.0-SNAPSHOT.jar --spring.profiles.active=dev
```

Check that <http://localhost:8080/actuator/health> returns `"status":"UP"`.

Log in as the local administrator:

```powershell
$login = Invoke-RestMethod http://localhost:8080/api/v1/auth/login -Method Post -ContentType application/json -Body '{"username":"admin","password":"medusa_dev_admin"}'
Invoke-RestMethod http://localhost:8080/api/v1/auth/me -Headers @{ Authorization = "Bearer $($login.accessToken)" }
```

To browse and try the whole API, open <http://localhost:8080/swagger-ui.html>, call `login`, and paste the `accessToken` under **Authorize**. This page exists only in the `dev` profile.

**3. Start the frontend**

Open `medusa-web` in VS Code and use its terminal:

```powershell
cd medusa-web
npm ci
npm start
```

Open <http://localhost:4200>. If Node reports version 20, run `nvm use 24.21.0` first.

### Without Docker

Use any PostgreSQL 18. Create an empty `medusa_db` database and a user that owns it, then set these variables in the terminal or the IntelliJ run configuration:

```powershell
$env:MEDUSA_DB_URL = "jdbc:postgresql://localhost:5432/medusa_db"
$env:MEDUSA_DB_USERNAME = "your-user"
$env:MEDUSA_DB_PASSWORD = "your-password"
```

## Test

```powershell
.\mvnw.cmd verify
```

```powershell
cd medusa-web; npm test -- --watch=false
```

`verify` also runs the Testcontainers integration tests (`*IT`). Without Docker they are reported as **skipped**, not passed.

## Configuration

The same build runs for every client, so these come from the environment. The `dev` profile supplies local defaults; without it, startup fails if one is missing.

| Variable | Purpose | `dev` default |
| --- | --- | --- |
| `MEDUSA_INSTANCE_ID` | Stable lowercase slug for this instance | `dev` |
| `MEDUSA_PUBLIC_BASE_URL` | Public URL of this instance | `http://localhost:8080` |
| `MEDUSA_DB_URL` | JDBC URL | `jdbc:postgresql://localhost:5433/medusa_db` |
| `MEDUSA_DB_USERNAME` | Database user | `medusa` |
| `MEDUSA_DB_PASSWORD` | Database password | `medusa_dev` |
| `MEDUSA_JWT_PRIVATE_KEY_FILE` | File with this instance's RSA signing key | A throwaway key, new at each start |
| `MEDUSA_JWT_PRIVATE_KEY` | The key itself, instead of a file | |
| `MEDUSA_ACCESS_TOKEN_LIFETIME` | How long a login lasts (optional) | `15m` |
| `MEDUSA_DEV_ADMIN_PASSWORD` | Password of the local `admin` user. Used only in the `dev` profile, and only when that user is first created | `medusa_dev_admin` |
| `MEDUSA_SERVER_PORT` | HTTP port (optional) | `8080` |

Create a signing key with the command below (`openssl` comes with Git for Windows, in Git Bash). Use a different key for every instance, and never commit one.

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out medusa-jwt.pem
```

Never use the `dev` profile outside local development.
