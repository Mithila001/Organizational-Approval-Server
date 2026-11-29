# Troubleshooting local development

Run the diagnostic commands from the repository root in PowerShell unless a different directory is specified.

| Symptom | What to check |
| --- | --- |
| Java is missing or Maven selects another version | Set `JAVA_HOME` to the Java 25 JDK and prepend its `bin` directory to PATH for that terminal. Run `java -version` and `javac -version`. Both should report 25. |
| Docker connection fails | Start Docker Desktop in Linux containers mode. Run `docker info --format '{{.ServerVersion}}'` and expect a server version. |
| PostgreSQL connection fails | Use `docker compose ps postgres` and expect a healthy service. Check `docker compose logs postgres` for startup errors. The API uses port 5433 and the `oas_dev` login. Verify the password using the [manual login command](GETTING_STARTED.md#manual-setup). |
| A port is already in use | Run `Get-NetTCPConnection -LocalPort 5433,8080,5173 -State Listen -ErrorAction SilentlyContinue` to identify listeners. Stop the intended conflicting service through its normal controls before restarting. |
| Missing role or database | Rerun setup or use the [manual provisioning steps](GETTING_STARTED.md#manual-setup). Keep the existing database and role if present. |
| JWT key configuration fails | Confirm OpenSSL is installed for initial generation. For overrides, supply both absolute PEM paths to a matching RSA pair. Restore a missing private key from its backup if the public key already exists. |
| Seeder reports a conflict | Omit `-Seed` and start with existing accounts. The sample seed needs an empty application database on its first run. |
| Script execution is restricted | Inspect `Get-ExecutionPolicy -List`. If organizational policy permits it, unblock the reviewed script file with `Unblock-File -LiteralPath <script-path>`, or use the manual setup. |
| Frontend cannot reach the backend | Run `.\scripts\check.ps1` for direct and proxied readiness. Verify `OAS_API_PROXY_TARGET=http://127.0.0.1:8080` and `VITE_API_BASE_URL=/api/v1` in `client/.env`. Restart Vite after changes. |
| Sign-in fails | Confirm the database was seeded if using sample accounts and that both health checks pass. Use `127.0.0.1:5173` consistently to keep session cookies on the expected origin. |
| UI shows offline fixtures | Set `VITE_DEV_PREVIEW=false` in `client/.env`, remove any conflicting process override, and restart Vite. The offline preview uses fixtures when explicitly enabled. |

For deployment-specific failures, see the [deployment guide](../server/docs/project/DEPLOYMENT.md).
