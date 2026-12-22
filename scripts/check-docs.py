"""Check local Markdown paths and repository-local skill metadata (Python 3.10+).

No network, application runtime, credentials, or third-party dependencies.
Checks inline Markdown links (not HTML/reference-style links or heading anchors).
Use --root for an isolated fixture; default is the repository containing this script.
"""
import argparse
from pathlib import Path
import re
import subprocess
from urllib.parse import unquote, urlsplit

LINK = re.compile(r'\[[^\]\n]*\]\(\s*(<[^>\n]+>|[^\s)]+)(?:\s+["\'][^\n]*?["\'])?\s*\)')
FENCE = re.compile(r'^\s*(?:`{3,}|~{3,})')
NAME = re.compile(r'[a-z0-9]+(?:-[a-z0-9]+)*\Z')


def markdown_paths(root):
    """Check tracked Markdown plus new, nonignored files, not dependencies/logs."""
    result = subprocess.run(
        ['git', '-C', str(root), 'ls-files', '-z', '--cached',
         '--others', '--exclude-standard'],
        check=True, capture_output=True,
    )
    return sorted({
        root / p for p in result.stdout.decode('utf-8').split('\0')
        if p.endswith('.md') and (root / p).is_file()
    })


def links(path, root):
    fenced = False
    for number, line in enumerate(path.read_text(encoding='utf-8').splitlines(), 1):
        if FENCE.match(line):
            fenced = not fenced
            continue
        if fenced:
            continue
        line = re.sub(r'`+[^`]*`+', '', line)
        for match in LINK.finditer(line):
            target = match.group(1).strip('<>')
            parsed = urlsplit(target)
            if parsed.scheme or parsed.netloc or not parsed.path:
                continue
            # Root-relative Markdown links are repository-relative here.
            decoded = unquote(parsed.path)
            destination = ((root / decoded.lstrip('/')) if decoded.startswith('/')
                           else path.parent / decoded).resolve()
            if not destination.is_relative_to(root) or not destination.exists():
                yield f'{path.relative_to(root)}:{number}: invalid local target {target}'


def skill_errors(root):
    skills = root / '.agents' / 'skills'
    if not skills.is_dir():
        yield 'Missing .agents/skills/'
        return
    index = (root / 'AGENTS.md').read_text(encoding='utf-8') if (root / 'AGENTS.md').is_file() else ''
    for folder in sorted(p for p in skills.iterdir() if p.is_dir()):
        entry = folder / 'SKILL.md'
        relative = entry.relative_to(root).as_posix()
        if not entry.is_file():
            yield f'{relative}: missing entrypoint'
            continue
        lines = entry.read_text(encoding='utf-8').splitlines()
        if not lines or lines[0] != '---' or '---' not in lines[1:]:
            yield f'{relative}: missing YAML frontmatter'
            continue
        end = lines.index('---', 1)
        fields = {}
        for line in lines[1:end]:
            key, sep, value = line.partition(':')
            if sep and key in ('name', 'description'):
                if key in fields:
                    yield f'{relative}: duplicate {key}'
                fields[key] = value.strip().strip('"\'')
        # This project uses simple single-line name/description metadata.
        if fields.get('name') != folder.name or not NAME.fullmatch(folder.name) or len(folder.name) > 64:
            yield f'{relative}: name must match directory and use lowercase hyphenated syntax (max 64)'
        if not fields.get('description') or len(fields['description']) > 1024:
            yield f'{relative}: description required (max 1024)'
        if not any(line.strip() for line in lines[end + 1:]):
            yield f'{relative}: missing instructions'
        if f']({relative})' not in index:
            yield f'{relative}: not linked in AGENTS.md capability index'


def check(root):
    paths = markdown_paths(root)
    errors = [error for path in paths for error in links(path, root)]
    errors.extend(skill_errors(root))
    return paths, errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=Path(__file__).resolve().parents[1])
    args = parser.parse_args()
    root = args.root.resolve()
    try:
        paths, errors = check(root)
    except (OSError, UnicodeError, ValueError, subprocess.CalledProcessError) as exc:
        print(f'Documentation check could not complete: {exc}')
        return 1
    for error in errors:
        print(error)
    print(f'Checked {len(paths)} Markdown files and local skills: {len(errors)} error(s).')
    return int(bool(errors))


if __name__ == '__main__':
    raise SystemExit(main())
