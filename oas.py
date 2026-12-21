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
}


def main():
    parser = argparse.ArgumentParser(description="Organizational Approval System operations")
    commands = parser.add_subparsers(dest="command", required=True)
    for name, help_text in COMMANDS.items():
        command = commands.add_parser(name, help=help_text, description=help_text)
        command.add_argument("--env", required=True, choices=("dev", "demo", "prod"))
        if name in {"start", "stop", "restart", "status"}:
            command.add_argument("--service", choices=SERVICES, help="Select one service")
        if name == "populate":
            command.add_argument("--scenario", choices=SCENARIOS, required=True)
    args = parser.parse_args()
    try:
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
