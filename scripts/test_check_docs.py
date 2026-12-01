"""Small isolated tests for the documentation checker."""
import importlib.util
from pathlib import Path
import subprocess
import tempfile
import unittest

SPEC = importlib.util.spec_from_file_location('check_docs', Path(__file__).with_name('check-docs.py'))
checker = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(checker)


class DocumentationCheckTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name).resolve()
        subprocess.run(['git', 'init', '-q', str(self.root)], check=True)
        self.write('AGENTS.md', '[skill](.agents/skills/example/SKILL.md)\n')
        self.write('.agents/skills/example/SKILL.md',
                   '---\nname: example\ndescription: Verify examples.\n---\n# Steps\n')

    def write(self, relative, content):
        path = self.root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding='utf-8')

    def test_valid_links_and_skill(self):
        self.write('docs/read me.md', '# Doc')
        self.write('README.md', '[local](docs/read%20me.md#heading)\n'
                   '[remote](https://example.com/path)\n'
                   '`[example](missing.md)`\n'
                   '```markdown\n[example](missing.md)\n```\n')
        _, errors = checker.check(self.root)
        self.assertEqual([], errors)

    def test_missing_target(self):
        self.write('README.md', '[bad](missing.md)\n')
        _, errors = checker.check(self.root)
        self.assertTrue(any('invalid local target' in error for error in errors))

    def test_skill_name_and_index(self):
        self.write('AGENTS.md', '# No skill index\n')
        self.write('.agents/skills/example/SKILL.md',
                   '---\nname: wrong\ndescription: Verify.\n---\n# Steps\n')
        _, errors = checker.check(self.root)
        self.assertTrue(any('name must match' in error for error in errors))
        self.assertTrue(any('not linked in AGENTS.md' in error for error in errors))

    def test_ignored_markdown_is_not_loaded(self):
        self.write('.gitignore', 'runtime/\n')
        self.write('runtime/private.md', '[bad](missing.md)\n')
        _, errors = checker.check(self.root)
        self.assertEqual([], errors)


if __name__ == '__main__':
    unittest.main()
