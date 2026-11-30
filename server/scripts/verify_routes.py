"""Check the maintained route inventory against controllers or a generated OpenAPI document."""

from collections import Counter
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = ROOT / "server/docs/api/route-manifest.json"
VERBS = "GET|POST|PUT|DELETE|PATCH"


def operations_from_java():
    for path in (ROOT / "server/src/main/java").rglob("*Controller.java"):
        code = path.read_text(encoding="utf-8")
        prefix = re.search(r'@RequestMapping\("([^"]+)"\)', code)
        for mapping in re.finditer(
            rf'@(?:[\w.]+\.)?({VERBS.title()})Mapping\b(?:\(\s*(?:path\s*=\s*)?"([^"]+)")?',
            code,
        ):
            yield mapping[1].upper(), (prefix[1] if prefix else "") + (mapping[2] or "")


def operations_from_json(spec):
    for route, item in spec["paths"].items():
        for method in item:
            if re.fullmatch(VERBS, method.upper()):
                yield method.upper(), route


def check_spec(spec):
    for route, item in spec["paths"].items():
        for method, operation in item.items():
            if not re.fullmatch(VERBS, method.upper()):
                continue
            responses = operation["responses"]
            if not any(status.startswith("2") for status in responses):
                sys.exit(f"Missing success response: {method.upper()} {route}")
            public = {"/api/v1/health", "/api/v1/auth/csrf", "/api/v1/auth/login",
                      "/api/v1/auth/refresh", "/api/v1/auth/logout"}
            if route not in public and not any(
                "bearerAuth" in requirement for requirement in operation.get("security", [])
            ):
                sys.exit(f"Missing bearer authentication: {method.upper()} {route}")
            if any("bearerAuth" in requirement for requirement in operation.get("security", [])):
                for status in ("401", "403"):
                    if "application/problem+json" not in responses.get(status, {}).get("content", {}):
                        sys.exit(f"Missing {status} problem response: {method.upper()} {route}")
            if route != "/api/v1/health":
                for status, response in responses.items():
                    if status.startswith(("4", "5")) and "application/problem+json" not in response.get("content", {}):
                        sys.exit(f"Invalid {status} error content: {method.upper()} {route}")
            for parameter in operation.get("parameters", []):
                if parameter["name"] == "page" and parameter["schema"].get("minimum") != 0:
                    sys.exit("Incorrect page minimum")
                if parameter["name"] == "size" and (parameter["schema"].get("minimum"), parameter["schema"].get("maximum")) != (1, 100):
                    sys.exit("Incorrect page size bounds")
    csrf = spec["paths"]["/api/v1/auth/csrf"]["get"]
    if csrf.get("parameters"):
        sys.exit("CSRF endpoint must not declare a token query parameter")
    for route in ("/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout"):
        if not any("csrfHeader" in requirement for requirement in spec["paths"][route]["post"].get("security", [])):
            sys.exit(f"Missing CSRF requirement for {route}")
    if not any("refreshCookie" in requirement and "csrfHeader" in requirement for requirement in spec["paths"]["/api/v1/auth/refresh"]["post"].get("security", [])):
        sys.exit("Missing refresh cookie requirement")
    for name, fields in (("CsrfResponse", {"token"}), ("HealthStatus", {"status"})):
        if set(spec["components"]["schemas"][name]["properties"]) != fields:
            sys.exit(f"Incorrect fields in {name}")
    if "Problem" not in spec["components"]["schemas"]:
        sys.exit("Missing Problem schema")
    for route, fields in (
        ("/api/v1/letters", {"workflowId", "title", "body"}),
        ("/api/v1/letters/{letterId}/submit", {"expectedVersion", "entryId", "reason"}),
        ("/api/v1/letters/{letterId}/actions", {"taskId", "expectedRevisionId", "action"}),
        ("/api/v1/workflows", {"name"}),
    ):
        body = spec["paths"][route]["post"]["requestBody"]["content"]["application/json"]["schema"]
        reference = body.get("$ref", "")
        name = reference.removeprefix("#/components/schemas/")
        schema = spec["components"]["schemas"].get(name, {}) if reference != name else {}
        if not fields.issubset(schema.get("properties", {})):
            sys.exit(f"Missing typed request fields for POST {route}")


def main():
    if len(sys.argv) > 2:
        sys.exit("Usage: verify_routes.py [openapi.json]")
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    expected = Counter((entry["method"], entry["path"]) for entry in manifest)
    if not expected or any(count != 1 for count in expected.values()) or any(
        not re.fullmatch(VERBS, method) or not path.startswith("/api/v1/")
        for method, path in expected
    ):
        sys.exit("Invalid or duplicate route in manifest")
    spec = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8")) if len(sys.argv) == 2 else None
    actual = Counter(operations_from_json(spec) if spec is not None else operations_from_java())
    if actual != expected:
        sys.exit(f"Missing: {dict(expected - actual)}\nUnexpected or duplicate: {dict(actual - expected)}")
    if spec is not None:
        check_spec(spec)
    print(f"Matched {len(expected)} method/path pairs against the route manifest.")


if __name__ == "__main__":
    main()
