#!/usr/bin/env python3
"""MM-P199 (Dec 23): the bug note for a failed nightly full phone test, written to stdout as Markdown.

The note carries the evidence itself, so it can be read from the app or by a chat that cannot open Actions:
what went wrong, the last 20 steps, the end of each random-tap run and any crash lines.

Usage: python3 tools/nightly-note.py <phone-out dir> <run number> <short sha> <run url>
"""
import glob
import os
import re
import sys

out, run, sha, url = (sys.argv[1:5] + ["", "", "", ""])[:4]
REPO = os.environ.get("GITHUB_REPOSITORY", "hubbub0/Mess-Machine")
MAX_LINE = 300
MAX_BODY = 60000


def read(path):
    try:
        with open(path, encoding="utf-8", errors="replace") as f:
            return [l.rstrip("\r\n") for l in f]
    except OSError:
        return []


def block(lines):
    # a ``` inside the text would end the block early
    clean = [l.replace("```", "'''")[:MAX_LINE] for l in lines]
    return "```\n" + "\n".join(clean) + "\n```\n"


steps = read(os.path.join(out, "steps.txt"))
parts = [f"The nightly full phone test (both long random runs) failed on main at {sha}, run {run}. "
         "Everyday builds only run a short random test, so this is the first sign.\n"]

bad = [l for l in steps if re.search(r"NOT |CRASH|TIMED OUT|failed|went away|crashes found", l)]
parts.append("**What went wrong**\n")
parts.append(block(bad) if bad else "No step says what failed (look at the crash lines and the random-tap tails below).\n")

if os.path.isdir(out + "-first") or os.path.isdir("phone-out-first"):
    parts.append("The test phone itself died on the first try; these are from the second try.\n")

parts.append("**Last 20 steps**\n")
parts.append(block(steps[-20:]) if steps else "No steps were written (the test stopped before its first step).\n")

monkeys = sorted(glob.glob(os.path.join(out, "monkey-*.txt")))
if monkeys:
    parts.append("**Random taps, the end of each run**\n")
    for m in monkeys:
        lines = read(m)
        seed = os.path.basename(m)[len("monkey-"):-len(".txt")]
        hit = next((i for i, l in enumerate(lines) if re.search(r"// (CRASH|NOT RESPONDING)", l)), None)
        if hit is not None:
            # the touches just before the crash or freeze, and what Android said about it
            shown = lines[max(0, hit - 15):hit + 40]
            parts.append(f"Seed {seed}: crash or freeze at line {hit + 1} of {len(lines)}\n")
        else:
            shown = lines[-25:]
            parts.append(f"Seed {seed}: last 25 of {len(lines)} lines\n")
        parts.append(block(shown))
else:
    parts.append("No random-tap run started.\n")

crash = read(os.path.join(out, "crashes-readable.txt")) or read(os.path.join(out, "crashes.txt"))
if crash:
    parts.append("**Crash lines**" + (" (readable names)" if read(os.path.join(out, "crashes-readable.txt")) else "") + "\n")
    parts.append(block(crash[:80]))
else:
    parts.append("No crash lines in the phone's log.\n")

nr = read(os.path.join(out, "not-running.txt"))
if nr:
    parts.append("**When the app was not running**\n")
    parts.append(block(nr[-15:]))

parts.append(f"Everything else: the ci-log-phone-nightly branch (https://github.com/{REPO}/tree/ci-log-phone-nightly), "
             f"screenshots on the phone-screens-nightly release, the run at {url}\n")

body = "\n".join(parts)
if len(body) > MAX_BODY:
    body = body[:MAX_BODY] + "\n```\n(cut to fit a note)\n"
print(body)
