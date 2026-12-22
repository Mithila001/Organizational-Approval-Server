"""Cheap configuration regression checks. No Docker or working data needed."""
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from scripts.operations import config


class SettingsTest(unittest.TestCase):
    def test_precedence_and_environment_target(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / ".env.example").touch()
            (root / ".env.demo").write_text("OAS_FRONTEND_PORT=9100\nDOCKER_HOST=tcp://foreign-host\n")
            mounted = root / "mounted"
            mounted.mkdir()
            (mounted / "OAS_FRONTEND_PORT").write_text("9101\n")
            (mounted / "OAS_DB_USER").write_text("oas_demo")
            externals = {"OAS_CONFIG_DIR": str(mounted), "OAS_FRONTEND_PORT": "9102"}
            with patch.object(config, "ROOT", root), patch.dict(os.environ, externals, clear=True):
                self.assertEqual("9102", config.Settings("demo")["OAS_FRONTEND_PORT"])
                del os.environ["OAS_FRONTEND_PORT"]
                self.assertEqual("9101", config.Settings("demo")["OAS_FRONTEND_PORT"])
                del os.environ["OAS_CONFIG_DIR"]
                self.assertEqual("9100", config.Settings("demo")["OAS_FRONTEND_PORT"])
                self.assertNotIn("DOCKER_HOST", config.Settings("demo").compose_env())
                os.environ["OAS_DB_USER"] = "oas_prod"
                with self.assertRaisesRegex(config.Error, "OAS_DB_USER"):
                    config.Settings("demo").check_identity()

    def test_retained_database_never_generates_replacement_credentials(self):
        with tempfile.TemporaryDirectory() as directory, patch.dict(os.environ, {}, clear=True):
            root = Path(directory)
            with patch.object(config, "ROOT", root):
                with self.assertRaisesRegex(config.Error, "Restore OAS_DB_PASSWORD"):
                    config.Settings("dev").prepare(persistent=True)
            self.assertEqual([], list(root.iterdir()))


if __name__ == "__main__":
    unittest.main()
