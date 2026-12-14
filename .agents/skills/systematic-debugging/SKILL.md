---
name: systematic-debugging
description: Use when investigating a StarFlow runtime failure, crash report, or reproducible behavior bug.
---

# Systematic Debugging

- Read the relevant error log and trace the first project-owned frame to its callers.
- Reproduce the path from input or lifecycle event to the failing state before editing.
- Check platform, thread, and resource-lifetime assumptions at native or asynchronous boundaries.
- Make the smallest root-cause fix; do not silence errors or disable the affected feature.
- Verify with a focused compile or runtime reproduction where practical, and state what was not exercised.
- Keep local logs as evidence; do not present a historical log as the current result.
