"""Private media access through the locally owned Docker PostgreSQL image."""
import os
import subprocess

from .config import Error
from .snapshots import AREAS, empty_media, media_root

BOUNDARY = """
test ! -L /media/ready
for area in incoming quarantine ready/images ready/documents; do
  test ! -L "/media/$area"
  if test -e "/media/$area"; then
    test -d "/media/$area"
    test -z "$(find "/media/$area" ! -type f ! -type d -print -quit)"
    test -z "$(find "/media/$area" -type f -links +1 -print -quit)"
  fi
done
"""

LAYOUT = """
test -z "$(find /media/ready -mindepth 1 -maxdepth 1 ! -name images ! -name documents -print -quit)"
"""


def binary(command, *, env=None, source=None, output=None, capture=False, timeout=1800, action):
    """Stream bytes directly; never print command environment or archive contents."""
    try:
        result = subprocess.run(command, env=env, stdin=source or subprocess.DEVNULL,
                                stdout=subprocess.PIPE if capture else (output or subprocess.DEVNULL),
                                stderr=subprocess.PIPE, timeout=timeout, check=False)
    except subprocess.TimeoutExpired:
        raise Error(f"{action} timed out. Inspect the maintenance state before retrying.") from None
    if result.returncode:
        raise Error(f"{action} failed (exit {result.returncode}). Check storage, permissions and Docker state.")
    return result.stdout.decode("utf-8").strip() if capture else None


class Media:
    def __init__(self, docker, *, create=False):
        self.docker = docker
        self.dev = docker.settings.env == "dev"
        if self.dev:
            root = media_root(docker.settings)
            if create:
                root.mkdir(mode=0o700, parents=True, exist_ok=True)
            if root.exists() and not root.is_dir():
                raise Error("Dev media root must be a directory.")
            if "," in str(root):
                raise Error("Choose a Dev media path without commas for the Docker mount.")
            self.exists = root.is_dir()
            self.mount = f"type=bind,source={root},target=/media"
            self.owner = f"{os.getuid()}:{os.getgid()}" if os.name != "nt" else ""
        else:
            name = f"{docker.project}_media_data"
            self.exists = name in docker.volumes
            if not self.exists and create:
                docker.docker("volume", "create", "--label", f"com.docker.compose.project={docker.project}",
                              "--label", "com.docker.compose.volume=media_data", name)
                self.exists = True
                docker.volumes.add(name)
            self.mount = f"type=volume,source={name},target=/media,volume-nocopy"
            self.owner = "10001:10001"
            if self.exists:
                attached = docker.docker("ps", "-aq", "--filter", f"volume={name}").splitlines()
                expected = docker.containers().get("server", {}).get("Id", "")
                if any(not expected.startswith(item) for item in attached):
                    raise Error("A foreign container uses the deployment media volume.")
    def run(self, code, *args, read_only=False, source=None, output=None, capture=False):
        mount = self.mount + (",readonly" if read_only else "")
        image = self.docker.containers().get("postgres", {}).get("Image") or "postgres:18.4"
        return binary(["docker", "run", "--rm", "--pull=never", "-i", "--network", "none", "--mount", mount,
                       "--entrypoint", "/bin/sh", image, "-ec", code, "oas-media", *args],
                      source=source, output=output, capture=capture, action="Private media operation")

    def usage(self):
        if not self.exists:
            return 0
        return int(self.run(BOUNDARY + """
            cd /media
            total=0
            for area in "$@"; do
              if test -d "$area"; then
                bytes=$(find "$area" -type f -printf '%s\n' | awk '{sum+=$1} END {printf "%.0f", sum}')
                total=$((total + bytes))
              fi
            done
            printf '%s\n' "$total"
            """, *AREAS, capture=True, read_only=True))

    def archive(self, path):
        if not self.exists:
            empty_media(path)
            return
        with path.open("wb") as output:
            self.run(BOUNDARY + """
                cd /media
                # No storage was created yet when core initialization has never run.
                count=0
                for area in "$@"; do test ! -d "$area" || count=$((count + 1)); done
                if test "$count" -eq 0; then
                  cd "$(mktemp -d)"
                  mkdir -p "$@"
                else
                  test "$count" -eq 4
                fi
                tar --format=ustar -czf - -- "$@"
                """, *AREAS, output=output, read_only=True)

    def stage(self, archive, token, size):
        with archive.open("rb") as source:
            self.run(BOUNDARY + """
                cd /media
                available=$(df -Pk . | awk 'NR==2 {print $4}')
                test "$available" -ge "$2"
                umask 077
                mkdir -p incoming quarantine ready/images ready/documents
                """ + LAYOUT + """
                mkdir ".$1-stage"
                tar --no-same-owner --no-same-permissions -xzf - -C ".$1-stage"
                if test -n "$3"; then
                  chown -R "$3" ".$1-stage"
                  if test "$4" = deployment; then chown "$3" .; fi
                fi
                """, token, str(size // 1024 + 16384), self.owner,
                     "dev" if self.dev else "deployment", source=source)

    def install(self, token):
        self.run(BOUNDARY + LAYOUT + """
            cd /media
            mkdir -m 700 ".$1-previous"
            for area in incoming quarantine ready; do
              mv -- "$area" ".$1-previous/$area"
              mv -- ".$1-stage/$area" "$area"
            done
            """, token)

    def rollback(self, token):
        self.run("""
            cd /media
            if test -d ".$1-previous"; then
              for area in incoming quarantine ready; do
                if test -d ".$1-previous/$area"; then
                  test ! -d "$area" || mv -- "$area" ".$1-stage/$area"
                  mv -- ".$1-previous/$area" "$area"
                fi
              done
            fi
            """, token)

    def clear_native(self):
        if not self.dev:
            raise Error("Expected native Dev media. Docker media is removed with its owned volume.")
        if self.exists:
            self.run(BOUNDARY + """
                cd /media
                for area in "$@"; do
                  if test -d "$area"; then find "$area" -mindepth 1 -depth -delete; fi
                done
                """, *AREAS)

    def discard(self, token):
        # Only the operation's generated directories beneath the already checked mount.
        self.run('cd /media; rm -rf -- ".$1-stage" ".$1-previous"', token)
