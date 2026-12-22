import unittest
from unittest.mock import patch

import check_openapi


class PublishedPortTest(unittest.TestCase):
    def test_waits_for_loopback_binding_and_rejects_other_interfaces(self):
        with patch.object(check_openapi, "command", side_effect=["", "127.0.0.1:54321"]):
            with patch.object(check_openapi.time, "sleep"):
                self.assertEqual(54321, check_openapi.published_port("fixture", {}))
        with patch.object(check_openapi, "command", return_value="0.0.0.0:54321"):
            with self.assertRaises(check_openapi.CheckFailure):
                check_openapi.published_port("fixture", {})
