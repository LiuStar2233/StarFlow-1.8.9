"""Compare regular files in two directories by relative path and SHA-256."""

import argparse
import hashlib
from pathlib import Path


def file_hash(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def files_by_relative_path(root: Path) -> dict[str, Path]:
    return {
        path.relative_to(root).as_posix(): path
        for path in root.rglob("*")
        if path.is_file() and not path.is_symlink()
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("left", type=Path)
    parser.add_argument("right", type=Path)
    args = parser.parse_args()
    roots = [args.left.resolve(), args.right.resolve()]
    for root in roots:
        if not root.is_dir():
            parser.error(f"not a directory: {root}")
    left, right = (files_by_relative_path(root) for root in roots)
    left_names, right_names = set(left), set(right)
    missing_right = sorted(left_names - right_names)
    missing_left = sorted(right_names - left_names)
    changed = sorted(name for name in left_names & right_names
                     if file_hash(left[name]) != file_hash(right[name]))
    for label, names in (("Only in left", missing_right),
                         ("Only in right", missing_left), ("Content differs", changed)):
        for name in names:
            print(f"{label}: {name}")
    if not (missing_right or missing_left or changed):
        print(f"Directories match ({len(left)} files).")
    else:
        print(f"Different: {len(missing_right)} missing on right, "
              f"{len(missing_left)} missing on left, {len(changed)} changed.")


if __name__ == "__main__":
    main()
