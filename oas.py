"""Operational command entry point. Run from any working directory."""
import argparse
import sys

from scripts.operations.config import Error
from scripts.operations.lifecycle import execute

SCENARIOS = ("Demo-CeylonAxisEngineering-Basic", "Demo-CeylonAxisEngineering-Full")
SERVICES = ("database", "backend", "frontend", "scanner")
COMMANDS = {
    "setup": "Prepare configuration, keys and local dependencies",
    "validate": "Check effective configuration and Docker targets without changes",
    "initialize": "Provision PostgreSQL and run core initialization once",
    "populate": "Explicitly populate a disposable Ceylon Axis organization",
    "build": "Build the deployment images",
    "start": "Start services using the current artifacts",
    "stop": "Stop services while preserving data",
    "restart": "Stop and start services using the latest built artifacts",
    "status": "Report configuration, core initialization and service health",
    "backup": "Create, list, verify or prune complete database and media snapshots",
    "restore": "Stage and restore a snapshot to its original environment",
    "reset": "Explicitly reset application data, its database or the environment",
}


def main():
    parser = argparse.ArgumentParser(description="Organizational Approval System operations")
    commands = parser.add_subparsers(dest="command", required=True)
    for name, help_text in COMMANDS.items():
        command = commands.add_parser(name, help=help_text, description=help_text)
        command.add_argument("--env", required=True, choices=("dev", "demo", "prod"))
        if name in {"start", "stop", "restart", "status"}:
            command.add_argument("--service", choices=SERVICES, help="Select one service")
        if name == "build":
            command.add_argument("--service", choices=("backend", "frontend"),
                                 help="Build just one deployment image")
            command.add_argument("--refresh", action="store_true",
                                 help="Check for newer base images and redownload locked dependencies")
        if name == "populate":
            command.add_argument("--scenario", choices=SCENARIOS, required=True)
        if name == "backup":
            operation = command.add_mutually_exclusive_group()
            operation.add_argument("--list", dest="list_snapshots", action="store_true")
            operation.add_argument("--verify", action="store_true")
            operation.add_argument("--prune", action="store_true")
            operation.add_argument("--automatic", action="store_true", help="Create a scheduled snapshot")
            command.add_argument("--snapshot", help="Snapshot ID, required with --verify")
        if name in {"restore", "reset"}:
            command.add_argument("--confirm", required=True, metavar="ENV",
                                 help="Type the target environment again to authorize replacement")
        if name == "restore":
            operation = command.add_mutually_exclusive_group(required=True)
            operation.add_argument("--snapshot")
            operation.add_argument("--recover", action="store_true",
                                   help="Recover a journaled backup, restore or environment reset")
        if name == "reset":
            command.add_argument("--scope", required=True, choices=("application-data", "database", "environment"))
            command.add_argument("--skip-backup", action="store_true", help="Only for disposable Dev or Demo")
    args = parser.parse_args()
    if args.command == "backup" and args.verify != bool(args.snapshot):
        parser.error("--verify and --snapshot must be supplied together")
    if args.command in {"restore", "reset"} and args.confirm != args.env:
        parser.error("--confirm must match --env")
    if args.command == "reset" and args.skip_backup and args.env == "prod":
        parser.error("--skip-backup is limited to Dev and Demo")
    try:
        if args.command in {"backup", "restore", "reset"}:
            from scripts.operations.maintenance import execute_maintenance
            return execute_maintenance(args)
        return execute(args)
    except (Error, OSError) as error:
        message = str(error) if isinstance(error, Error) else (
            "Cannot access a required file or tool. Check permissions and availability."
        )
        print(f"ERROR: {message}", file=sys.stderr)
        return 1
    except KeyboardInterrupt:
        print("INFO: Interrupted.")
        return 130


if __name__ == "__main__":
    raise SystemExit(main())
