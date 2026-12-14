# Checks

The same checks as the pipeline (`.github/workflows/secdevops.yml`), on your own machine.
Run them from the root of the repository, in Git Bash (Windows) or a terminal (macOS, Linux).
You need Docker, and a JDK 21+ for the SBOM and the tests.

| Pipeline box | Command |
|---|---|
| Secret scan | `checks/run.sh secrets` |
| SCA + SBOM | `checks/run.sh sca` |
| SAST | `checks/run.sh sast` |
| IaC scan (from step 4) | `checks/run.sh iac` |
| Tests in the PR build | `checks/run.sh tests` (or `./mvnw test` per component); no JDK, or a test cannot open a socket: `checks/run.sh tests-in-docker` |
| Deploy to test + DAST | `docker compose up -d --build --wait` then `checks/run.sh dast` |
| All of the above except DAST | `checks/run.sh all` |
