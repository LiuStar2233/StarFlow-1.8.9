# Developer tools

These scripts are standalone Python utilities. Run them with Python 3 from any working directory; paths are passed as arguments.

## Directory tree

```bash
python tools/file_tree.py . --max-depth 3
python tools/file_tree.py src/main/java --output /tmp/starflow-tree.txt
```

Hidden entries and common generated/runtime directories (`.git`, `.gradle`, `.idea`, `build`, `run`, and `__pycache__`) are omitted.

## Directory comparison

```bash
python tools/compare_directories.py path/to/left path/to/right
```

Reports files present on only one side and files whose SHA-256 contents differ.

## Legacy resource cleanup

```bash
python tools/clean_legacy_resources.py src/main/resources
python tools/clean_legacy_resources.py src/main/resources --apply
```

The first command only reports obsolete Realms/Twitch keys in UTF-8 `.lang` and `.properties` files. Review the output before using `--apply`, which removes matching lines. `run/` is not scanned unless explicitly passed.

Windows `.bat` launchers are provided beside the scripts and forward command-line arguments.
