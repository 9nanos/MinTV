"""Fail unless the Lagsidan release-gate unit tests really ran and passed.

The signing preflight (tools/signing/release_guard.py) only signs a commit whose
check-and-build is green. That job runs every unit test, so a green check means
LagsidanReleaseGateTest passed, unless the test was skipped, ignored or deleted.
This guard closes that gap: it reads the JUnit XML results and requires every
listed class to have run at least its minimum number of tests, with none
skipped, failed or in error.
"""
import argparse
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

# Class -> minimum number of executed tests. Raise the minimum when tests are added.
REQUIRED = {
    'tv.own.owntv.features.home.LagsidanReleaseGateTest': 5,
}


def check(results_dir: Path, required=REQUIRED):
    """Return a list of problems; empty means the gate ran completely and passed."""
    problems = []
    for name, minimum in required.items():
        report = results_dir / f'TEST-{name}.xml'
        if not report.is_file():
            problems.append(f'{name}: no result in {results_dir} (test deleted or renamed?)')
            continue
        suite = ET.parse(report).getroot()
        count = lambda key: int(suite.get(key, '0'))
        ran = count('tests') - count('skipped')
        if count('skipped'):
            problems.append(f'{name}: {count("skipped")} test(s) skipped or @Ignore')
        if count('failures') or count('errors'):
            problems.append(f'{name}: {count("failures")} failure(s), {count("errors")} error(s)')
        if ran < minimum:
            problems.append(f'{name}: {ran} test(s) ran, at least {minimum} required')
    return problems


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('results_dir', nargs='+', type=Path,
                        help='JUnit XML directories, e.g. app/build/test-results/testStandardDebugUnitTest')
    args = parser.parse_args(argv)
    failed = False
    for directory in args.results_dir:
        problems = check(directory)
        for problem in problems:
            print(f'::error::Release gate: {problem}')
        failed |= bool(problems)
        if not problems:
            print(f'Release gate complete in {directory}: {", ".join(REQUIRED)}')
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
