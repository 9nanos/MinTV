"""The release-gate guard must catch a skipped, failed, missing or shrunken gate test."""
import importlib.util
from pathlib import Path
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location('require_release_gate', ROOT / 'tools/release/require_release_gate.py')
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)

NAME = 'tv.own.owntv.features.home.LagsidanReleaseGateTest'


class RequireReleaseGateTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.dir = Path(self.tmp.name)

    def write(self, tests=5, skipped=0, failures=0, errors=0):
        (self.dir / f'TEST-{NAME}.xml').write_text(
            f'<testsuite name="{NAME}" tests="{tests}" skipped="{skipped}" '
            f'failures="{failures}" errors="{errors}"></testsuite>')

    def test_complete_green_run_passes(self):
        self.write()
        self.assertEqual([], gate.check(self.dir))
        self.assertEqual(0, gate.main([str(self.dir)]))

    def test_missing_result_fails(self):
        self.assertIn('no result', gate.check(self.dir)[0])
        self.assertEqual(1, gate.main([str(self.dir)]))

    def test_ignored_test_fails(self):
        self.write(skipped=1)
        self.assertTrue(any('skipped' in p for p in gate.check(self.dir)))

    def test_failure_fails(self):
        self.write(failures=1)
        self.assertTrue(any('failure' in p for p in gate.check(self.dir)))

    def test_fewer_tests_than_required_fails(self):
        self.write(tests=4)
        self.assertTrue(any('at least 5' in p for p in gate.check(self.dir)))

    def test_minimum_matches_the_test_class(self):
        source = (ROOT / 'app/src/test/java/tv/own/owntv/features/home/LagsidanReleaseGateTest.kt').read_text()
        self.assertEqual(gate.REQUIRED[NAME], source.count('@Test'))


if __name__ == '__main__':
    unittest.main()
