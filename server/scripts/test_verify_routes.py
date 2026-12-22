import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("verify_routes", Path(__file__).with_name("verify_routes.py"))
routes = importlib.util.module_from_spec(spec)
spec.loader.exec_module(routes)


class RouteContractTest(unittest.TestCase):
    def test_named_mapping_and_multiple_lifecycle_paths_are_not_silently_omitted(self):
        source = '''
        @RequestMapping(value = "/api/v1")
        class ExampleController {
          @PostMapping(value = "/me/profile/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
          void upload() {}
          @PostMapping({"/fields/{fieldId}/publish", "/fields/{fieldId}/reactivate"})
          void lifecycle() {}
          @GetMapping void index() {}
        }
        '''
        self.assertEqual(set(routes.operations_in_java(source)), {
            ("POST", "/api/v1/me/profile/photo"),
            ("POST", "/api/v1/fields/{fieldId}/publish"),
            ("POST", "/api/v1/fields/{fieldId}/reactivate"),
            ("GET", "/api/v1"),
        })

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
