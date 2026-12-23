"""Run xcodebuild with concise, live XCTest progress and a complete log on disk."""
import json
from pathlib import Path
import re
import subprocess
import sys
import time


def show(message):
    print(message, flush=True)


def count_tests(command, directory):
    enumeration = directory / "tests.json"
    log = directory / "enumeration.log"
    # Enumeration can create its own result bundle. Reserve any caller-supplied path for the real run.
    options = iter(command)
    enumerate_command = []
    for argument in options:
        if argument == "-resultBundlePath":
            next(options, None)
        else:
            enumerate_command.append(argument)
    with log.open("w") as output:
        status = subprocess.run(
            [*enumerate_command, "-enumerate-tests", "-test-enumeration-style", "flat",
             "-test-enumeration-format", "json", "-test-enumeration-output-path", str(enumeration)],
            stdout=output, stderr=subprocess.STDOUT,
        )
    if status.returncode == 0:
        try:
            report = json.loads(enumeration.read_text())
            return sum(len(plan["enabledTests"]) for plan in report["values"])
        except (OSError, ValueError, KeyError, TypeError):
            pass
    show(f"Could not count the tests. Continuing with a running counter. Details: {log}")
    return None


def run_tests(command, directory, total):
    log = directory / "xcodebuild.log"
    show(f"Full Xcode log: {log}")
    show("Building and starting XCTest…")
    case_line = re.compile(r"^Test Case '-\[([^ ]+) ([^]]+)\]' (started|passed|failed|skipped)(.*)$")
    position = 0
    summary = None
    active = None
    with log.open("w", buffering=1, encoding="utf-8") as output, subprocess.Popen(
        command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, errors="replace",
    ) as process:
        for line in process.stdout:
            output.write(line)
            message = line.strip()
            match = case_line.match(message)
            if match:
                suite, case, outcome, duration = match.groups()
                if outcome == "started":
                    if active is not None:
                        show(f"\tFAILED ({time.monotonic() - active:.2f} s; no XCTest result)")
                    active = time.monotonic()
                    position += 1
                    progress = f"{position}/{total}" if total is not None else str(position)
                    show(f"[{progress}] {suite}.{case}")
                else:
                    show(f"\t{outcome.upper()}{duration}")
                    active = None
            elif message.startswith("Executed "):
                summary = message
            elif message.startswith("** TEST "):
                if active is not None:
                    show(f"\tFAILED ({time.monotonic() - active:.2f} s; no XCTest result)")
                    active = None
                if summary:
                    show(summary)
                show(message)
            elif message.endswith(".xcresult") and message.startswith("/"):
                show(f"Xcode test report: {message}")
            elif "error:" in message or message.startswith("Test skipped -"):
                show(message[:500])
        status = process.wait()
        if active is not None:
            show(f"\tFAILED ({time.monotonic() - active:.2f} s; no XCTest result)")
        return status


def main():
    directory = Path(sys.argv[1]).resolve()
    command = sys.argv[2:]
    show("Counting selected iOS integration tests…")
    total = count_tests(command, directory)
    if total is not None:
        show(f"Selected tests: {total}")
    return run_tests(command, directory, total)


if __name__ == "__main__":
    sys.exit(main())
