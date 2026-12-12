"""
Release notes from the commit history, for the "What's new" popup and the GitHub release page.

Every push to main is a release tagged vX.Y.Z, so a release's changes are the commits since the
previous tag. Each commit's subject is the headline; its body, unwrapped, is the description.
Commits that only touch docs, tooling or CI are left out, and the Android notes leave out
Roku-only changes.

    python3 tools/release_notes.py NEW_VERSION APP_JSON RELEASE_MD [ROKU_JSON]

APP_JSON gets the notes for the newest releases (this one first) for the app to bundle.
RELEASE_MD gets this release's notes in Markdown, for the GitHub release page.
ROKU_JSON, if given, gets the same as APP_JSON with the Roku channel's changes.
"""
import json
import re
import subprocess
import sys

ANDROID = ("app/", "build.gradle.kts", "settings.gradle.kts", "gradle/", "gradle.properties")
ROKU = ("roku/",)
KEEP_RELEASES = 15
TRAILER = re.compile(r"^[A-Za-z-]+: ")  # Co-Authored-By:, Signed-off-by: and the like


def git(*args):
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout


def version_key(tag):
    return tuple(int(p) for p in tag.lstrip("v").split("."))


def tags():
    found = [t for t in git("tag", "--list", "v*").split() if re.fullmatch(r"v\d+\.\d+\.\d+", t)]
    return sorted(found, key=version_key)


def unwrap(body):
    """Joins wrapped lines into paragraphs and drops trailers."""
    paragraphs, current = [], []
    for line in body.splitlines():
        line = line.strip()
        if not line or TRAILER.match(line):
            if current:
                paragraphs.append(" ".join(current))
                current = []
            continue
        current.append(line)
    if current:
        paragraphs.append(" ".join(current))
    return "\n\n".join(paragraphs)


def changes(rev_range, areas):
    out = []
    log = git("log", "--no-merges", "--format=%H%x1f%s%x1f%b%x1e", rev_range)
    for entry in log.split("\x1e"):
        entry = entry.strip()
        if not entry:
            continue
        sha, subject, body = (entry.split("\x1f") + ["", ""])[:3]
        files = git("diff-tree", "--no-commit-id", "--name-only", "-r", "--root", sha).split()
        if not any(f.startswith(areas) for f in files):
            continue
        out.append({"title": subject.strip(), "details": unwrap(body)})
    return out


def releases(new_version, areas):
    """[(version, range)] newest first: the new release, then the tagged ones."""
    known = tags()
    ranges = []
    if known:
        ranges.append((new_version, f"{known[-1]}..HEAD"))
    else:
        ranges.append((new_version, "HEAD"))
    for i in range(len(known) - 1, -1, -1):
        prev = known[i - 1] if i > 0 else None
        ranges.append((known[i].lstrip("v"), f"{prev}..{known[i]}" if prev else known[i]))
    return ranges[:KEEP_RELEASES]


def main():
    new_version, app_json, release_md = sys.argv[1], sys.argv[2], sys.argv[3]
    app_notes = [
        {"version": v, "changes": changes(r, ANDROID)} for v, r in releases(new_version, ANDROID)
    ]
    with open(app_json, "w") as f:
        json.dump(app_notes, f, indent=1, ensure_ascii=False)
    if len(sys.argv) > 4:
        roku_notes = [{"version": v, "changes": changes(r, ROKU)} for v, r in releases(new_version, ROKU)]
        with open(sys.argv[4], "w") as f:
            json.dump(roku_notes, f, indent=1, ensure_ascii=False)

    current = changes(releases(new_version, ANDROID + ROKU)[0][1], ANDROID + ROKU)
    lines = ["## What's new", ""]
    for c in current:
        lines.append(f"- **{c['title']}**")
        if c["details"]:
            lines.extend("  " + p for p in c["details"].split("\n\n"))
    if not current:
        lines.append("- Documentation and build changes only.")
    with open(release_md, "w") as f:
        f.write("\n".join(lines) + "\n")
    print(f"{len(current)} change(s) in v{new_version}; {len(app_notes)} release(s) bundled")


if __name__ == "__main__":
    main()
