---
name: repository-maintenance
description: Use when changing repository documentation, developer tools, ignore rules, or project layout.
---

# Repository Maintenance

- Inspect tracked and untracked content before moving or removing files; preserve user data and existing local changes.
- Keep project documentation in `.agents/`, except the root README entry points and files required by tooling conventions.
- Keep generated reports out of source control; document how to reproduce them instead of checking in stale snapshots.
- Make maintenance scripts accept paths and options rather than embedding machine-specific locations.
- Make scripts that edit files preview changes by default and require an explicit write option.
- Keep `.gitignore` scoped to generated and local data; use `.gitkeep` only for an intentionally preserved empty directory.
- Do not add test placeholders when the project has no test setup.
