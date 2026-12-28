"""Upload the Maven repository built from an untrusted pull request to EldoNexus without executing anything in it."""

import argparse
import base64
import os
import re
import sys
import urllib.parse
import urllib.request
from pathlib import Path

GROUPS = {"io.github.kaktushose", "io.github.kaktushose.jda-commands"}
ARTIFACT_ID = re.compile(r"[a-z0-9-]+")
METADATA = re.compile(r"maven-metadata\.xml(\.(md5|sha1|sha256|sha512))?")
REPOSITORY_URL = "https://eldonexus.de/repository/maven-snapshots/"


def fail(message: str) -> None:
    """Stop the upload with the message."""
    raise SystemExit(f"Refusing to deploy: {message}")


def coordinates(path: Path, pull_request: str) -> tuple[str, str, str | None]:
    """Return group, artifact and version (None for artifact metadata) of a file, refusing any path a build of this pull request can't produce."""
    parts = path.parts
    version_pattern = rf"\d+(\.\d+)*\+pr-{re.escape(pull_request)}-SNAPSHOT"
    if len(parts) >= 4 and re.fullmatch(version_pattern, parts[-2]):
        group, artifact, version = ".".join(parts[:-3]), parts[-3], parts[-2]
        release = version.removesuffix("-SNAPSHOT")
        file_pattern = rf"{re.escape(artifact)}-{re.escape(release)}-\d{{8}}\.\d{{6}}-\d+(-[a-z]+)?\.(jar|pom|module)(\.(md5|sha1|sha256|sha512))?"
        if not (METADATA.fullmatch(path.name) or re.fullmatch(file_pattern, path.name)):
            fail(f"{path} is no artifact of {artifact} {version}")
    elif len(parts) >= 3 and METADATA.fullmatch(path.name):
        group, artifact, version = ".".join(parts[:-2]), parts[-2], None
    else:
        fail(f"{path} is no snapshot of pull request {pull_request}")
    if group not in GROUPS:
        fail(f"group {group} of {path} is not a jda-commands group")
    if not ARTIFACT_ID.fullmatch(artifact):
        fail(f"artifact id {artifact} of {path} is malformed")
    return group, artifact, version


def upload_order(path: Path) -> int:
    """Sort artifacts before version metadata before artifact metadata, as Maven deploys them."""
    if not METADATA.fullmatch(path.name):
        return 0
    return 1 if path.parent.name.endswith("-SNAPSHOT") else 2


def upload(root: Path, path: Path, authorization: str) -> None:
    """PUT one file to the repository at its path relative to the artifact directory."""
    url = REPOSITORY_URL + urllib.parse.quote(path.as_posix())
    request = urllib.request.Request(url, data=(root / path).read_bytes(), method="PUT", headers={
        "Authorization": authorization,
        "Content-Type": "application/octet-stream",
    })
    with urllib.request.urlopen(request) as response:
        print(f"{response.status} {path}", file=sys.stderr)


def arguments() -> argparse.Namespace:
    """Parse the artifact directory and the pull request number from the command line."""
    parser = argparse.ArgumentParser(
        description=__doc__,
        epilog="Reads NEXUS_USERNAME and NEXUS_PASSWORD. Prints one group:artifact:version line per deployed artifact.",
    )
    parser.add_argument("artifacts", type=Path, help="local Maven repository built from the pull request")
    parser.add_argument("pull_request", help="number of the pull request the artifacts were built from")
    return parser.parse_args()


def main() -> None:
    """Validate every file in the directory before uploading any of them."""
    args = arguments()
    root = args.artifacts.resolve()
    pull_request = args.pull_request
    if not pull_request.isdigit():
        fail(f"pull request number {pull_request} is malformed")
    if any(path.is_symlink() for path in root.rglob("*")):
        fail("the artifacts contain symbolic links")
    files = sorted((path.relative_to(root) for path in root.rglob("*") if path.is_file()), key=lambda it: (upload_order(it), it))
    deployed = sorted({(group, artifact, version) for group, artifact, version in (coordinates(path, pull_request) for path in files) if version})
    if not deployed:
        fail("the artifacts contain no snapshot")
    credentials = f"{os.environ['NEXUS_USERNAME']}:{os.environ['NEXUS_PASSWORD']}"
    authorization = "Basic " + base64.b64encode(credentials.encode()).decode()
    for path in files:
        upload(root, path, authorization)
    for group, artifact, version in deployed:
        print(f"{group}:{artifact}:{version}")


if __name__ == "__main__":
    main()
