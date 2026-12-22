"""Check public build routing without running Docker builds."""

from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import oas
from scripts.operations import lifecycle


class BuildTest(unittest.TestCase):
    def test_selective_build_and_opt_in_refresh(self):
        variants = (
            ([], ("server", "frontend")),
            (["--service", "backend"], ("server",)),
            (["--service", "frontend", "--refresh"],
             ("--pull", "--no-cache", "--build-arg", "OAS_REFRESH_DEPENDENCIES=true", "frontend")),
        )
        with tempfile.TemporaryDirectory() as directory, patch.object(lifecycle, "ROOT", Path(directory)):
            for options, expected in variants:
                with (
                    self.subTest(options=options),
                    patch("sys.argv", ["oas.py", "build", "--env", "demo", *options]),
                    patch.object(lifecycle, "Settings"),
                    patch.object(lifecycle, "lock"),
                    patch.object(lifecycle, "Docker") as docker,
                    redirect_stdout(StringIO()),
                ):
                    self.assertIsNone(oas.main())
                    docker.return_value.compose.assert_called_once_with("build", *expected, timeout=1800)
