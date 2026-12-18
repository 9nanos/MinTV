"""StrictMode CI summary: parsing of a fake logcat and wiring that never fails the device job."""
from pathlib import Path
import os
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/strictmode'))
import summarize  # noqa: E402

FAKE_LOGCAT = """\
--------- beginning of main
12-18 10:00:00.100  4321  4321 D StrictMode: StrictMode policy violation; ~duration=12 ms: android.os.strictmode.DiskReadViolation
12-18 10:00:00.100  4321  4321 D StrictMode: \tat android.os.StrictMode$AndroidBlockGuardPolicy.onReadFromDisk(StrictMode.java:1666)
12-18 10:00:00.100  4321  4321 D StrictMode: \tat android.database.sqlite.SQLiteDatabase.open(SQLiteDatabase.java:1200)
12-18 10:00:00.100  4321  4321 D StrictMode: \tat tv.own.owntv.data.ChannelStore.load(ChannelStore.kt:42)
12-18 10:00:00.100  4321  4321 D StrictMode: \tat tv.own.owntv.OwnTVApp.onCreate(OwnTVApp.kt:30)
12-18 10:00:01.100  4321  4321 D StrictMode: StrictMode policy violation; ~duration=3 ms: android.os.strictmode.DiskReadViolation
12-18 10:00:01.100  4321  4321 D StrictMode: \tat android.os.StrictMode$AndroidBlockGuardPolicy.onReadFromDisk(StrictMode.java:1666)
12-18 10:00:01.100  4321  4321 D StrictMode: \tat tv.own.owntv.data.ChannelStore.load(ChannelStore.kt:42)
12-18 10:00:02.100  4321  4321 D StrictMode: StrictMode policy violation; ~duration=80 ms: android.os.strictmode.NetworkViolation
12-18 10:00:02.100  4321  4321 D StrictMode: \tat java.net.Socket.connect(Socket.java:646)
12-18 10:00:02.100  4321  4321 D StrictMode: \tat tv.own.owntv.net.Probe.run(Probe.kt:7)
12-18 10:00:03.100  4321  4330 D StrictMode: StrictMode policy violation: android.os.strictmode.LeakedClosableViolation: A resource was acquired at attached stack trace but never released.
12-18 10:00:03.100  4321  4330 D StrictMode: \tat android.os.StrictMode.trackActivity(StrictMode.java:1)
"""


class StrictModeSummaryTest(unittest.TestCase):
    def test_counts_types_and_top_app_frames(self):
        violations = summarize.parse(FAKE_LOGCAT)
        self.assertEqual([v['type'] for v in violations],
                         ['DiskReadViolation', 'DiskReadViolation', 'NetworkViolation', 'LeakedClosableViolation'])
        report = summarize.summarize(violations, 'fake.txt')
        self.assertIn('Totalt **4**', report)
        self.assertIn('| DiskReadViolation | 2 |', report)
        self.assertIn('| 2 | DiskReadViolation | `tv.own.owntv.data.ChannelStore.load(ChannelStore.kt:42)` |', report)
        self.assertIn('| 1 | NetworkViolation | `tv.own.owntv.net.Probe.run(Probe.kt:7)` |', report)
        self.assertIn('1 överträdelser saknade ram', report)

    def test_cli_picks_fullest_log_and_never_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            stream = Path(tmp, 'stream.txt')
            dump = Path(tmp, 'dump.txt')
            stream.write_text(FAKE_LOGCAT)
            dump.write_text(FAKE_LOGCAT.splitlines()[0])
            out = Path(tmp, 'summary.md')
            script = ROOT / 'tools/strictmode/summarize.py'
            result = subprocess.run([sys.executable, '-I', script, '--out', out, dump, stream,
                                     Path(tmp, 'missing.txt')], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn('Källa: `stream.txt`', out.read_text())
            empty = subprocess.run([sys.executable, '-I', script], capture_output=True, text=True)
            self.assertEqual(empty.returncode, 0)
            self.assertIn('Ingen StrictMode-logg hittades', empty.stdout)

    def test_capture_wrapper_keeps_wrapped_exit_status(self):
        with tempfile.TemporaryDirectory() as tmp:
            env = dict(os.environ, PATH=f'{tmp}:{os.environ["PATH"]}')
            Path(tmp, 'adb').write_text('#!/bin/sh\nexit 1\n')  # adb unavailable: capture must not matter
            Path(tmp, 'adb').chmod(0o755)
            capture = ROOT / 'tools/strictmode/capture.sh'
            for status in (0, 3):
                result = subprocess.run(['bash', capture, Path(tmp, 'out'), '--', 'sh', '-c', f'exit {status}'],
                                        env=env, capture_output=True, text=True)
                self.assertEqual(result.returncode, status)

    def test_device_job_wraps_runner_without_changing_tests(self):
        workflow = (ROOT / '.github/workflows/android.yml').read_text()
        self.assertIn('script: bash tools/strictmode/capture.sh strictmode-logs -- bash tools/run-tv-regressions.sh',
                      workflow)


if __name__ == '__main__':
    unittest.main()
