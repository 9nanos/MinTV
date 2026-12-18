#!/usr/bin/env python3
"""Summarise StrictMode violations from `adb logcat -v threadtime -s StrictMode:*` output.

Reports the number of violations per type and the most common first app frame (the topmost
`tv.own.owntv` stack frame of each violation). Observation only: it never fails on bad input.
Several files may be given (e.g. a live stream and a final dump of the same log); the one with
the most violations is summarised, since they are overlapping views of one log.

Usage: summarize.py [--top N] [--out summary.md] <logcat-file>...
"""
from __future__ import annotations

import argparse
import re
import sys
from collections import Counter
from pathlib import Path

APP_PACKAGE = 'tv.own.owntv.'
# threadtime: "12-18 10:00:00.123  1234  1250 D StrictMode: message"
_PREFIX = re.compile(r'^\S+\s+\S+\s+(\d+)\s+\d+\s+[VDIWEF]\s+StrictMode\s*:\s?(.*)$')
_START = re.compile(r'StrictMode policy violation')
_TYPE = re.compile(r'android\.os\.strictmode\.(\w+)')
_FRAME = re.compile(r'^\s*at\s+([\w$.<>]+)\(([^)]*)\)')


def parse(text: str) -> list[dict]:
    """Return one dict per violation: {'type', 'frames'} (frames are `method(file:line)`)."""
    violations: list[dict] = []
    current: dict | None = None
    current_pid = None
    for raw in text.splitlines():
        match = _PREFIX.match(raw)
        pid, body = (match.group(1), match.group(2)) if match else (None, raw)
        if _START.search(body):
            kind = _TYPE.search(body)
            current = {'type': kind.group(1) if kind else 'Unknown', 'frames': []}
            current_pid = pid
            violations.append(current)
            continue
        if current is None or (pid is not None and current_pid is not None and pid != current_pid):
            continue
        if current['type'] == 'Unknown':
            kind = _TYPE.search(body)
            if kind:
                current['type'] = kind.group(1)
        frame = _FRAME.match(body)
        if frame:
            current['frames'].append(f'{frame.group(1)}({frame.group(2)})')
    return violations


def first_app_frame(frames: list[str]) -> str | None:
    return next((frame for frame in frames if frame.startswith(APP_PACKAGE)), None)


def summarize(violations: list[dict], source: str, top: int = 15) -> str:
    lines = ['## StrictMode-överträdelser (x86_64Debug, Home-regressioner)', '']
    lines.append(f'Källa: `{source}`. Totalt **{len(violations)}** överträdelser.')
    if not violations:
        lines += ['', 'Ingen StrictMode-logg hittades (avbröts emulatorsteget?).' if source == 'ingen logg'
                  else 'Inga StrictMode-överträdelser hittades i loggen.']
        return '\n'.join(lines) + '\n'
    by_type = Counter(v['type'] for v in violations)
    lines += ['', '| Typ | Antal |', '|---|---:|']
    lines += [f'| {kind} | {count} |' for kind, count in by_type.most_common()]
    app_frames = Counter()
    without_app_frame = 0
    for violation in violations:
        frame = first_app_frame(violation['frames'])
        if frame:
            app_frames[(violation['type'], frame)] += 1
        else:
            without_app_frame += 1
    lines += ['', f'### Vanligaste översta `{APP_PACKAGE.rstrip(".")}`-ramar (topp {top})', '']
    if app_frames:
        lines += ['| Antal | Typ | Ram |', '|---:|---|---|']
        lines += [f'| {count} | {kind} | `{frame}` |'
                  for (kind, frame), count in app_frames.most_common(top)]
    else:
        lines.append('Ingen överträdelse hade en ram i appens paket.')
    if without_app_frame:
        lines += ['', f'{without_app_frame} överträdelser saknade ram i `{APP_PACKAGE.rstrip(".")}` '
                      '(system/bibliotek eller stackspår utan app-kod).']
    return '\n'.join(lines) + '\n'


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('logs', nargs='*')
    parser.add_argument('--top', type=int, default=15)
    parser.add_argument('--out')
    args = parser.parse_args(argv)
    best: tuple[list[dict], str] = ([], 'ingen logg')
    for name in args.logs:
        path = Path(name)
        if not path.is_file():
            continue
        violations = parse(path.read_text(errors='replace'))
        if len(violations) > len(best[0]) or best[1] == 'ingen logg':
            best = (violations, path.name)
    report = summarize(best[0], best[1], args.top)
    if args.out:
        Path(args.out).write_text(report)
    sys.stdout.write(report)
    return 0


if __name__ == '__main__':
    try:
        sys.exit(main(sys.argv[1:]))
    except Exception as error:  # Observation only: never fail the CI job.
        print(f'StrictMode-sammanfattning misslyckades: {error}', file=sys.stderr)
        sys.exit(0)
