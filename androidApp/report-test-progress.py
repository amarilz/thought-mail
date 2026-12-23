"""Show live Android instrumentation progress while retaining the Gradle log."""
from collections import Counter
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from threading import Lock, Thread
from uuid import uuid4


def report_device(stream, token, output_lock, counts):
    started = {}
    outcomes = {0: "PASSED", -1: "FAILED", -2: "FAILED", -3: "SKIPPED", -4: "SKIPPED"}
    for line in stream:
        try:
            event = json.loads(line)
        except ValueError:
            continue
        if event.get("token") != token:
            continue
        name = f"{event['class'].rsplit('.', 1)[-1]}.{event['test']}"
        status = event["status"]
        key = (event["current"], event["class"], event["test"])
        progress = f"[{event['current']}/{event['total']}] {name}"
        with output_lock:
            if status == 1:
                started[key] = event["time"]
                print(progress, flush=True)
            elif status in outcomes:
                start = started.pop(key, None)
                duration = f" ({(event['time'] - start) / 1000:.2f} s)" if start is not None else ""
                outcome = outcomes[status]
                counts[outcome] += 1
                if start is None:
                    print(progress, flush=True)
                print(f"\t{outcome}{duration}", flush=True)
                if event.get("detail") and outcome == "FAILED":
                    print(f"\t{event['detail']}", flush=True)


def main():
    serial = os.environ["ANDROID_SERIAL"]

    root = Path("build/android-integration").resolve()
    root.mkdir(parents=True, exist_ok=True)
    log = Path(tempfile.mkdtemp(prefix="run.", dir=root)) / "gradle.log"
    print(f"Full Gradle log: {log}", flush=True)
    print(f"Starting Android verification on {serial}…", flush=True)
    token = uuid4().hex
    output_lock = Lock()
    counts = Counter()
    watcher = subprocess.Popen(
        ["adb", "-s", serial, "logcat", "-v", "raw", "-T", "1", "-s", "ThoughtMailTestProgress:I"],
        stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, errors="replace",
    )
    thread = Thread(target=report_device, args=(watcher.stdout, token, output_lock, counts))
    thread.start()
    try:
        with log.open("w", buffering=1, encoding="utf-8") as output, subprocess.Popen(
            ["./gradlew", ":shared:testAndroidHostTest", ":androidApp:connectedIntegrationAndroidTest",
             ":shared:assembleAndroidDeviceTest",
             "--console=plain", "-Pthoughtmail.integration=true", *sys.argv[1:],
             f"-Pandroid.testInstrumentationRunnerArguments.thoughtmailProgressToken={token}"],
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, errors="replace",
        ) as gradle:
            for line in gradle.stdout:
                output.write(line)
                message = line.rstrip()
                if (message.startswith(("[Android unit]", "\tPASSED (", "\tFAILED (", "\tSKIPPED (", "BUILD "))
                        or (message.startswith("> Task") and message.endswith(" FAILED"))):
                    with output_lock:
                        print(message, flush=True)
            status = gradle.wait()
    finally:
        watcher.terminate()
        watcher.wait()
        thread.join()
        watcher.stdout.close()

    if counts:
        print(f"Tests reported: {sum(counts.values())} · {counts['PASSED']} passed · "
              f"{counts['FAILED']} failed · {counts['SKIPPED']} skipped", flush=True)
    else:
        print("No live test events received. See the Gradle log for details.", flush=True)
    print(f"Full Gradle log: {log}", flush=True)
    return status


if __name__ == "__main__":
    sys.exit(main())
