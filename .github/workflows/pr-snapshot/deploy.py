"""Deploys the Maven artifacts of a pull request build to EldoNexus.

The artifacts come from a build of pull request code, which may be untrusted. Nothing in them is executed: every POM
is only parsed for its coordinates, which must name a jda-commands group and the snapshot version of the given pull
request, and Maven's deploy-file uploads the jar, sources and javadoc next to it. Maven runs in an empty directory so
no project or extension from the artifacts is picked up.

Usage: deploy.py <artifact directory> <pull request number>
Prints one ``group:artifact:version`` line per deployed artifact.
"""

import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ElementTree
from pathlib import Path

GROUPS = {"io.github.kaktushose", "io.github.kaktushose.jda-commands"}
ARTIFACT_ID = re.compile(r"^[a-z0-9-]+$")
POM_NAMESPACE = "{http://maven.apache.org/POM/4.0.0}"
DEPLOY_GOAL = "org.apache.maven.plugins:maven-deploy-plugin:3.1.4:deploy-file"
REPOSITORY_ID = "eldonexus"
REPOSITORY_URL = "https://eldonexus.de/repository/maven-snapshots/"


def fail(message: str) -> None:
    """Stops the deployment with the message."""
    raise SystemExit(f"Refusing to deploy: {message}")


def coordinates(pom: Path) -> tuple[str, str, str]:
    """Reads group, artifact and version from a POM that has no parent."""
    root = ElementTree.parse(pom).getroot()
    if root.find(f"{POM_NAMESPACE}parent") is not None:
        fail(f"{pom.name} declares a parent")
    values = [root.findtext(f"{POM_NAMESPACE}{tag}") for tag in ("groupId", "artifactId", "version")]
    if not all(values):
        fail(f"{pom.name} lacks groupId, artifactId or version")
    return values[0].strip(), values[1].strip(), values[2].strip()


def validate(root: Path, pom: Path, pull_request: str) -> tuple[str, str, str]:
    """Checks that the POM names an allowed artifact of this pull request and sits at its Maven path."""
    group, artifact, version = coordinates(pom)
    if group not in GROUPS:
        fail(f"group {group} is not a jda-commands group")
    if not ARTIFACT_ID.fullmatch(artifact):
        fail(f"artifact id {artifact} is malformed")
    if not re.fullmatch(rf"\d+(\.\d+)*\+pr-{re.escape(pull_request)}-SNAPSHOT", version):
        fail(f"version {version} is not a snapshot of pull request {pull_request}")
    expected_directory = root.joinpath(*group.split("."), artifact, version)
    if pom.parent != expected_directory:
        fail(f"{pom} is not at the path of {group}:{artifact}:{version}")
    return group, artifact, version


def deploy(pom: Path) -> None:
    """Deploys the POM with its jar, sources and javadoc through Maven's deploy-file."""
    base = pom.with_suffix("")
    jar = base.with_name(base.name + ".jar")
    if not jar.is_file():
        fail(f"{jar.name} is missing")
    command = [
        "mvn",
        "--batch-mode",
        "--no-transfer-progress",
        DEPLOY_GOAL,
        f"-DrepositoryId={REPOSITORY_ID}",
        f"-Durl={REPOSITORY_URL}",
        f"-DpomFile={pom}",
        f"-Dfile={jar}",
        "-DgeneratePom=false",
    ]
    for classifier in ("sources", "javadoc"):
        attached = base.with_name(f"{base.name}-{classifier}.jar")
        if attached.is_file():
            command.append(f"-D{classifier}={attached}")
    with tempfile.TemporaryDirectory() as empty:
        subprocess.run(command, cwd=empty, check=True, stdout=sys.stderr)


def main() -> None:
    """Validates every POM in the directory before deploying any of them."""
    root = Path(sys.argv[1]).resolve()
    pull_request = sys.argv[2]
    if not pull_request.isdigit():
        fail(f"pull request number {pull_request} is malformed")
    if any(path.is_symlink() for path in root.rglob("*")):
        fail("the artifacts contain symbolic links")
    poms = sorted(root.rglob("*.pom"))
    if not poms:
        fail("the artifacts contain no POM")
    validated = [(pom, validate(root, pom, pull_request)) for pom in poms]
    for pom, (group, artifact, version) in validated:
        deploy(pom)
        print(f"{group}:{artifact}:{version}")


if __name__ == "__main__":
    main()
