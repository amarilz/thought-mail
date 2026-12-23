"""Generate Markdown release notes from the commits reachable from HEAD."""

import html
import re
import subprocess
import sys
from collections import defaultdict

VERSION_TAG = re.compile(r"v(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)", re.ASCII)
CONVENTIONAL = re.compile(r"^([a-z][a-z0-9-]*)(?:\(([^)]+)\))?(!)?:\s+(.+)$")
BREAKING = re.compile(
    r"^BREAKING(?: CHANGE|-CHANGE):[ \t]*(.*(?:\n[ \t]+[^\n]+)*)",
    re.MULTILINE,
)
SECTIONS = {
    "breaking": "Breaking Changes",
    "feat": "Features",
    "fix": "Bug Fixes",
    "perf": "Performance",
    "revert": "Reverts",
    "refactor": "Refactoring",
    "docs": "Documentation",
    "test": "Tests",
    "build": "Build",
    "ci": "CI",
    "style": "Style",
    "chore": "Maintenance",
    "other": "Other Changes",
}


def git(*args):
    return subprocess.check_output(["git", *args], encoding="utf-8", errors="replace")


def previous_tag(current_tag):
    at_head = set(git("tag", "--points-at", "HEAD").splitlines())
    candidates = [
        tag for tag in git("tag", "--merged", "HEAD").splitlines()
        if tag != current_tag and tag not in at_head and VERSION_TAG.fullmatch(tag)
    ]
    if not candidates:
        return None
    matches = [f"--match={tag}" for tag in candidates]
    return git("describe", "--tags", "--abbrev=0", *matches, "HEAD").strip()


def release_notes(tag, repository_url):
    base = previous_tag(tag)
    revision = f"{base}..HEAD" if base else "HEAD"
    log = git("log", "--topo-order", "-z", "--format=%H%x00%s%x00%b", revision)
    fields = log.removesuffix("\0").split("\0") if log else []
    groups = defaultdict(list)
    for sha, subject, body in zip(fields[::3], fields[1::3], fields[2::3], strict=True):
        match = CONVENTIONAL.fullmatch(subject)
        kind, scope, bang, message = match.groups() if match else ("other", None, None, subject)
        breaking_notes = [" ".join(note.split()) for note in BREAKING.findall(body)]
        section = "breaking" if bang or breaking_notes else kind
        if section not in SECTIONS:
            section = "other"
            scope = None
            message = subject
        label = f"**{html.escape(scope)}:** " if scope else ""
        link = f"[{sha[:7]}]({repository_url}/commit/{sha})"
        entry = f"- {label}{html.escape(message)} ({link})"
        for note in breaking_notes:
            if note and note != message:
                entry += f"\n  - {html.escape(note)}"
        groups[section].append(entry)

    lines = []
    if base:
        lines.extend([f"Changes since `{base}`.", ""])
    for section, title in SECTIONS.items():
        if groups[section]:
            lines.extend([f"## {title}", "", *groups[section], ""])
    if base:
        lines.append(f"[Full changelog]({repository_url}/compare/{base}...{tag})")
    return "\n".join(lines).rstrip()


if __name__ == "__main__":
    print(release_notes(*sys.argv[1:]))
