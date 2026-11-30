import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("verify_routes", Path(__file__).with_name("verify_routes.py"))
routes = importlib.util.module_from_spec(spec)
spec.loader.exec_module(routes)


class RouteContractTest(unittest.TestCase):
    def test_missing_bearer_is_rejected(self):
        document = {"paths": {"/api/v1/users": {"get": {"responses": {"200": {}}}}}}
        with self.assertRaisesRegex(SystemExit, "Missing bearer authentication"):
            routes.check_spec(document)

    def test_missing_success_response_is_rejected(self):
        document = {"paths": {"/api/v1/health": {"get": {"responses": {}}}}}
        with self.assertRaisesRegex(SystemExit, "Missing success response"):
            routes.check_spec(document)


if __name__ == "__main__":
    unittest.main()
