import importlib.util
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).with_name("verify_test_reports.py")
spec = importlib.util.spec_from_file_location("reports", SCRIPT)
reports = importlib.util.module_from_spec(spec)
spec.loader.exec_module(reports)


class ReportEvidenceTest(unittest.TestCase):
    def report(self, directory, name="SelectedIT", tests=2, skipped=0):
        directory.mkdir(parents=True, exist_ok=True)
        path = directory / f"TEST-com.oas.{name}.xml"
        path.write_text(f'<testsuite name="com.oas.{name}" tests="{tests}" failures="0" errors="0" skipped="{skipped}"/>')
        return path

    def test_targeted_integration_rerun_does_not_require_unrelated_unit_reports(self):
        with tempfile.TemporaryDirectory() as temp:
            self.report(Path(temp) / "failsafe-reports")
            result = subprocess.run([sys.executable, SCRIPT, "--reports-root", temp,
                                     "--since", "1", "--expect-it", "SelectedIT"], capture_output=True, text=True)
            self.assertEqual(0, result.returncode, result.stderr)

    def test_skipped_tests_are_not_accepted_as_evidence(self):
        with tempfile.TemporaryDirectory() as temp:
            self.report(Path(temp), skipped=1)
            with self.assertRaises(ValueError):
                reports.verify(Path(temp), {"SelectedIT"}, 1)

    def test_missing_selected_class_is_rejected_even_with_other_green_reports(self):
        with tempfile.TemporaryDirectory() as temp:
            self.report(Path(temp), name="OtherIT")
            with self.assertRaises(ValueError):
                reports.verify(Path(temp), {"SelectedIT"}, 1)

    def test_stale_reports_cannot_satisfy_a_current_rerun(self):
        with tempfile.TemporaryDirectory() as temp:
            path = self.report(Path(temp))
            os.utime(path, (1, 1))
            with self.assertRaisesRegex(ValueError, "Stale report"):
                reports.verify(Path(temp), {"SelectedIT"}, 2)


if __name__ == "__main__":
    unittest.main()
