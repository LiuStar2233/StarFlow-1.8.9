"""Print a compact, deterministic directory tree."""

import argparse
import os
from pathlib import Path

SKIP_DIRS = {".git", ".gradle", ".idea", "__pycache__", "build", "run"}


def render_tree(root: Path, max_depth: int) -> str:
    lines = [f"{root.name or root}"]

    def visit(folder: Path, prefix: str, depth: int) -> None:
        if max_depth >= 0 and depth >= max_depth:
            return
        try:
            entries = sorted(
                (entry for entry in folder.iterdir()
                 if not entry.name.startswith(".") and
                 not (entry.is_dir() and entry.name in SKIP_DIRS)),
                key=lambda entry: (not entry.is_dir(), entry.name.casefold()),
            )
        except OSError as error:
            lines.append(f"{prefix}[Unable to read: {error}]")
            return
        for index, entry in enumerate(entries):
            last = index == len(entries) - 1
            lines.append(f"{prefix}{'└── ' if last else '├── '}{entry.name}{'/' if entry.is_dir() else ''}")
            if entry.is_dir() and not entry.is_symlink():
                visit(entry, prefix + ("    " if last else "│   "), depth + 1)

    visit(root, "", 0)
    return "\n".join(lines)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("path", nargs="?", type=Path, default=Path.cwd())
    parser.add_argument("--max-depth", type=int, default=-1, help="-1 means unlimited")
    parser.add_argument("--output", type=Path, help="also write the tree to this file")
    args = parser.parse_args()
    root = args.path.resolve()
    if not root.is_dir():
        parser.error(f"not a directory: {root}")
    result = render_tree(root, args.max_depth)
    print(result)
    if args.output:
        args.output.write_text(result + os.linesep, encoding="utf-8")


if __name__ == "__main__":
    main()
