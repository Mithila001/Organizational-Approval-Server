"""Verify all baseline operations from Java mappings or a generated OpenAPI JSON file."""

from collections import Counter
import json
from pathlib import Path
import re
import sys


ROOT = Path(__file__).resolve().parents[2]
VERBS = "GET|POST|PUT|DELETE|PATCH"


def operations_from_java():
    controllers = ROOT / "server/src/main/java"
    for path in controllers.rglob("*Controller.java"):
        code = path.read_text(encoding="utf-8")
        prefix = re.search(r'@RequestMapping\("([^"]+)"\)', code)
        for mapping in re.finditer(
            rf'@(?:[\w.]+\.)?({VERBS.title()})Mapping\b(?:\(\s*(?:path\s*=\s*)?"([^"]+)")?',
            code,
        ):
            yield mapping[1].upper(), (prefix[1] if prefix else "") + (mapping[2] or "")


def operations_from_json(path):
    spec = json.loads(path.read_text(encoding="utf-8"))
    for route, item in spec["paths"].items():
        for method in item:
            if re.fullmatch(VERBS, method.upper()):
                yield method.upper(), route


def planned_operations(file, pattern):
    return Counter(
        (method, "/api/v1" + path)
        for method, path in re.findall(pattern, file.read_text(encoding="utf-8"), re.M)
    )


expected = planned_operations(
    ROOT / "planning/backend/ENDPOINT_PHASE_MAP.md",
    rf"^\| ({VERBS}) \| `(/[^`]+)` \|",
)
baseline = planned_operations(
    ROOT / "planning/baseline/API_CONTRACT.md",
    rf"^\| ({VERBS}) `(/[^`]+)` \|",
)
if expected != baseline or len(expected) != 82 or any(count != 1 for count in expected.values()):
    sys.exit(f"Phase map and baseline differ: {expected - baseline=} {baseline - expected=}")

actual = Counter(operations_from_json(Path(sys.argv[1])) if len(sys.argv) > 1 else operations_from_java())
if actual != expected:
    sys.exit(f"Missing: {dict(expected - actual)}\nUnexpected or duplicate: {dict(actual - expected)}")
if len(sys.argv) > 1:
    spec = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
    for route, item in spec["paths"].items():
        for method, operation in item.items():
            if not re.fullmatch(VERBS, method.upper()):
                continue
            responses = operation["responses"]
            if not any(status.startswith("2") for status in responses):
                sys.exit(f"Missing success response: {method.upper()} {route}")
            if any("bearerAuth" in requirement for requirement in operation.get("security", [])):
                for status in ("401", "403"):
                    content = responses.get(status, {}).get("content", {})
                    if "application/problem+json" not in content:
                        sys.exit(f"Missing {status} problem response: {method.upper()} {route}")
            if route != "/api/v1/health":
                for status, response in responses.items():
                    if status.startswith(("4", "5")) and "application/problem+json" not in response.get("content", {}):
                        sys.exit(f"Invalid {status} error content: {method.upper()} {route}")
    csrf = spec["paths"]["/api/v1/auth/csrf"]["get"]
    if csrf.get("parameters"):
        sys.exit("CSRF endpoint must not declare a token query parameter")
    for route in ("/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout"):
        if not any("csrfHeader" in requirement for requirement in spec["paths"][route]["post"].get("security", [])):
            sys.exit(f"Missing CSRF requirement for {route}")
    if "refreshCookie" not in spec["paths"]["/api/v1/auth/refresh"]["post"]["security"][0]:
        sys.exit("Missing refresh cookie requirement")
    for name, fields in (("CsrfResponse", {"token"}), ("HealthStatus", {"status"}),
                         ("Membership", {"workflowId", "nodeId", "requiredRole"})):
        if set(spec["components"]["schemas"][name]["properties"]) != fields:
            sys.exit(f"Incorrect fields in {name}")
    for item in spec["paths"].values():
        for operation in item.values():
            for parameter in operation.get("parameters", []):
                if parameter["name"] == "page" and parameter["schema"].get("minimum") != 0:
                    sys.exit("Incorrect page minimum")
                if parameter["name"] == "size" and (parameter["schema"].get("minimum"), parameter["schema"].get("maximum")) != (1, 100):
                    sys.exit("Incorrect page size bounds")
    for route, schema in (("/api/v1/letters", "CreateLetter"), ("/api/v1/workflows", "CreateWorkflow")):
        actual_ref = spec["paths"][route]["post"]["requestBody"]["content"]["application/json"]["schema"].get("$ref")
        if actual_ref != f"#/components/schemas/{schema}":
            sys.exit(f"Wrong creation request schema for {route}: {actual_ref}")
    for route, schema in (("/api/v1/letters", "LetterPage"), ("/api/v1/workflows", "WorkflowListPage"),
                          ("/api/v1/audit-events", "AuditPage"), ("/api/v1/me/notifications", "NotificationPage"),
                          ("/api/v1/workflows/{workflowId}/versions", "WorkflowVersionPage"),
                          ("/api/v1/workflows/{workflowId}/changes", "WorkflowChangePage"),
                          ("/api/v1/me/eligible-workflows", "EligibleWorkflowPage")):
        response = spec["paths"][route]["get"]["responses"]["200"]["content"]
        actual_ref = next(iter(response.values()))["schema"].get("$ref")
        if actual_ref != f"#/components/schemas/{schema}":
            sys.exit(f"Wrong page schema for {route}: {actual_ref}")
    for route in ("/api/v1/letters", "/api/v1/workflows", "/api/v1/units", "/api/v1/roles", "/api/v1/users"):
        if "201" not in spec["paths"][route]["post"]["responses"]:
            sys.exit(f"Missing 201 creation response: POST {route}")
    for route in ("/api/v1/auth/logout", "/api/v1/auth/change-password", "/api/v1/workflow-occupant-swaps"):
        if "204" not in spec["paths"][route]["post"]["responses"]:
            sys.exit(f"Missing 204 response: POST {route}")
    for name, fields in (("WorkflowListItem", {"id", "name", "mode", "version", "unfinishedCount"}),
                         ("EligibleWorkflowItem", {"id", "name", "mode", "versionId", "nodeId", "available", "unavailableReason"}),
                         ("WorkflowDetail", {"id", "name", "mode", "version", "structuralVersion", "nodes", "activePauses"}),
                         ("PermissionSummary", {"id", "key", "individualGrantable"}),
                         ("HrScopeView", {"kind", "unitIds"})):
        if set(spec["components"]["schemas"][name]["properties"]) != fields:
            sys.exit(f"Incorrect fields in {name}")
print("Matched all 82 method/path pairs exactly against the baseline and phase map.")
