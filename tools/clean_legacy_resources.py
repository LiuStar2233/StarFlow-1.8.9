"""Find or remove obsolete Realms/Twitch keys in UTF-8 language files."""

import argparse
from pathlib import Path

KEY_PREFIXES = ("options.stream", "mco.", "menu.realms", "tile.realmsInviter")
TEXT_SUFFIXES = {".lang", ".properties"}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("roots", nargs="+", type=Path,
                        help="directories to scan (for example src/main/resources)")
    parser.add_argument("--apply", action="store_true",
                        help="write changes; without this flag only report matches")
    args = parser.parse_args()
    changed_files = deleted_lines = 0

    for root_arg in args.roots:
        root = root_arg.resolve()
        if not root.is_dir():
            print(f"Skip missing directory: {root}")
            continue
        for path in root.rglob("*"):
            if not path.is_file() or path.is_symlink() or path.suffix.lower() not in TEXT_SUFFIXES:
                continue
            raw = path.read_bytes()
            has_bom = raw.startswith(b"\xef\xbb\xbf")
            try:
                content = raw.decode("utf-8-sig")
            except UnicodeDecodeError:
                print(f"Skip non-UTF-8 file: {path}")
                continue
            lines = content.splitlines(keepends=True)
            kept = []
            matches = []
            for number, line in enumerate(lines, 1):
                key = line.lstrip().partition("=")[0].strip()
                if "=" in line and key.startswith(KEY_PREFIXES):
                    matches.append(number)
                else:
                    kept.append(line)
            if not matches:
                continue
            print(f"{path}: lines {', '.join(map(str, matches))}")
            deleted_lines += len(matches)
            if args.apply:
                data = "".join(kept).encode("utf-8-sig" if has_bom else "utf-8")
                path.write_bytes(data)
                changed_files += 1

    if args.apply:
        print(f"Updated {changed_files} files; removed {deleted_lines} lines.")
    else:
        print(f"Preview only: {deleted_lines} matching lines. Pass --apply to remove them.")


if __name__ == "__main__":
    main()
