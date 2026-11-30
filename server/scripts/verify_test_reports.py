"""Validate current Surefire and Failsafe JUnit reports."""

import argparse
from pathlib import Path
import sys
from xml.etree import ElementTree


def verify(directory, expected, since):
    suites = {}
    for report in sorted(directory.glob("TEST-*.xml")):
        suite_name = report.stem.removeprefix("TEST-")
        if expected is not None and suite_name.rsplit(".", 1)[-1] not in expected:
            continue
        if report.stat().st_mtime < since:
            raise ValueError(f"Stale report: {report.name}")
        suite = ElementTree.parse(report).getroot()
        if suite.tag != "testsuite" or suite.get("name") != suite_name:
            raise ValueError(f"Unexpected suite name: {report.name}")
        simple = suite_name.rsplit(".", 1)[-1]
        if simple in suites:
            raise ValueError(f"Ambiguous class: {simple}")
        fields = ("tests", "failures", "errors", "skipped")
        counts = tuple(int(suite.attrib[field]) for field in fields)
        if counts[0] <= 0 or any(counts[1:]):
            raise ValueError(f"{suite_name}: {dict(zip(fields, counts))}")
        suites[simple] = counts[0]
    if not suites:
        raise ValueError(f"No current reports in {directory.name}")
    if expected is not None and (missing := expected - suites.keys()):
        raise ValueError(f"Missing classes in {directory.name}: {', '.join(sorted(missing))}")
    return len(suites), sum(suites.values())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reports-root", required=True, type=Path)
    parser.add_argument("--since", required=True, type=int)
    parser.add_argument("--expect-unit")
    parser.add_argument("--expect-it")
    parser.add_argument("--all", action="store_true")
    args = parser.parse_args()
    if args.all:
        if args.expect_unit is not None or args.expect_it is not None:
            parser.error("--all cannot be combined with expected classes")
    elif not args.expect_unit and not args.expect_it:
        parser.error("provide --all or at least one expected class list")

    try:
        for directory, selection in (
            ("surefire-reports", args.expect_unit),
            ("failsafe-reports", args.expect_it),
        ):
            if not args.all and selection is None:
                continue
            expected = None if args.all else {name.strip() for name in selection.split(",") if name.strip()}
            if expected == set():
                raise ValueError("An expected class list must not be empty")
            count, tests = verify(args.reports_root / directory, expected, args.since)
            print(f"{directory}: {count} classes, {tests} tests passed")
    except (ValueError, KeyError, OSError, ElementTree.ParseError) as error:
        print(f"Report verification failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
