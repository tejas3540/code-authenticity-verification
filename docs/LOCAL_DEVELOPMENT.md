# Local Development Guide

This guide starts the VeriCode backend and frontend on a developer workstation. It describes the local development setup; production deployment requires separate secrets, network, and infrastructure configuration.

## Prerequisites

Install or make available:

- **JDK 21** for the Spring Boot backend.
- **MySQL** for application data.
- **Docker Engine** (Docker Desktop on Windows/macOS is suitable) for isolated Java code execution.
- **Node.js and npm** for the React/Vite frontend.
- **Git** to clone the repository.

The backend includes the Maven Wrapper (`mvnw` and `mvnw.cmd`), so a separate global Maven installation is not required.

## 1. Clone the repository

```bash
git clone https://github.com/tejas3540/code-authenticity-verification.git
cd code-authenticity-verification
```

## 2. Create the local database

Start MySQL and create the database used by the default backend configuration:

```sql
CREATE DATABASE code_authentication;
```

The backend's example configuration uses this database name. If you choose another name, change the JDBC URL in the environment variable below.

## 3. Configure and start the backend

From the repository root, copy the safe example configuration. The real `application.properties` file is ignored by Git.

**PowerShell:**

```powershell
cd vericode-backend
Copy-Item src/main/resources/application.properties.example src/main/resources/application.properties

$env:SPRING_DATASOURCE_URL = "jdbc:mysql://localhost:3306/code_authentication"
$env:SPRING_DATASOURCE_USERNAME = "your_mysql_username"
$env:SPRING_DATASOURCE_PASSWORD = "your_local_mysql_password"

.\mvnw.cmd spring-boot:run
```

**macOS/Linux:**

```bash
cd vericode-backend
cp src/main/resources/application.properties.example src/main/resources/application.properties

export SPRING_DATASOURCE_URL="jdbc:mysql://localhost:3306/code_authentication"
export SPRING_DATASOURCE_USERNAME="your_mysql_username"
export SPRING_DATASOURCE_PASSWORD="your_local_mysql_password"

./mvnw spring-boot:run
```

Replace the example credentials with your local MySQL credentials. Do not commit real credentials. The default backend port is **8080**. The example configuration allows the Vite development origin `http://localhost:5173`; if your frontend uses a different origin, set `CORS_ALLOWED_ORIGINS` to that exact origin (or a comma-separated list of allowed origins) before starting the backend.

Verify that the API is running:

- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI JSON: http://localhost:8080/v3/api-docs

## 4. Start the frontend

Open a second terminal from the repository root.

**PowerShell:**

```powershell
cd vericode-frontend
Copy-Item .env.example .env
npm install
npm run dev
```

**macOS/Linux:**

```bash
cd vericode-frontend
cp .env.example .env
npm install
npm run dev
```

The example sets `VITE_API_BASE_URL=http://localhost:8080`. Change it in the local `.env` file if the backend is hosted elsewhere, then restart the Vite server. Vite exposes `VITE_*` values in the browser bundle, so never put passwords, tokens, or other secrets in frontend environment variables.

Open the Vite URL printed in the terminal (normally http://localhost:5173).

## 5. Enable isolated code execution

The backend starts student Java programs through Docker. Docker must be running on the **computer hosting the backend**, not merely on a separate browser/client computer.

Check that the Docker daemon is reachable:

```bash
docker info
```

The first code execution may need to download the Java 21 runtime image:

```bash
docker image pull eclipse-temurin:21-jdk
```

The code runner invokes containers with networking disabled and applies memory, CPU, and process limits. It also drops Linux capabilities and uses a read-only container filesystem with a temporary writable directory. If Docker is unavailable, code execution requests cannot run even if the web application itself is available.

## 6. Run checks

Run the complete backend test suite from `vericode-backend`:

**PowerShell:**

```powershell
.\mvnw.cmd -B -ntp test
```

**macOS/Linux:**

```bash
./mvnw -B -ntp test
```

Run frontend static analysis and create a production build from `vericode-frontend`:

```bash
npm run lint
npm run build
```

## Troubleshooting

| Symptom | Checks |
|---|---|
| Backend cannot connect to MySQL | Confirm MySQL is running; verify the JDBC URL, username, password, and database name. |
| Browser reports a CORS error | Set `CORS_ALLOWED_ORIGINS` to the exact frontend origin, including its port, and restart the backend. |
| Frontend cannot reach the API | Verify `VITE_API_BASE_URL` in `.env` and restart Vite after changing it. |
| Code execution reports that Docker is unavailable | Run `docker info` on the backend host and start Docker Engine/Desktop. |
| Maven reports an unsupported Java version | Check `java -version` and ensure JDK 21 is active in the terminal. |

## Configuration and secret handling

- Keep `vericode-backend/src/main/resources/application.properties` and `vericode-frontend/.env` local; both are ignored by Git.
- Commit only the example files, never real database passwords, access tokens, or deployment secrets.
- Treat frontend `VITE_*` variables as public configuration, not secret storage.
- Do not expose the Docker daemon socket or development database to untrusted networks.
