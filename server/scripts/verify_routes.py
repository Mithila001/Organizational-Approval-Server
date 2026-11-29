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
print("Matched all 82 method/path pairs exactly against the baseline and phase map.")
