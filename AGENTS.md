# JOSM local-first development policy

## Hard rule: GitHub Actions requires explicit instruction

Run builds and tests locally during normal development. Do not dispatch, rerun, or enable GitHub Actions unless the user explicitly requests a remote Actions test/build for the current change. Requests to edit code, test locally, push a branch, open a PR, or iterate on a preview do not authorize remote Actions. A previous remote run does not authorize repeated runs for later edits. A release request authorizes only the agreed release checks.

Keep every workflow manual-only (`workflow_dispatch`). Do not add push, pull_request, schedule, workflow_run, repository_dispatch or workflow_call triggers without explicit user approval to change this policy. Do not create temporary workflows or use another repository to bypass it.

Before an authorized dispatch, finish local checks, state the exact commit and selected workflow, and run once. Inspect a failure and repair locally before requesting/using authorization for a further remote run. Record the run URL and outcome. Never describe local Linux proof as Windows/macOS verification.

## Local loop

- Java 21+: `./build.sh test` builds dist/fotoshi_official.jar and runs the core checks.
- GUI: `./scripts/gui-smoke.sh` uses an isolated profile. On headless Linux use `xvfb-run -a ./scripts/gui-smoke.sh` when Xvfb is installed.
- Native plugin install: `FOTOSHI_GUI_MAIN=InstallSmoke FOTOSHI_GUI_PROFILE=native-install ./scripts/gui-smoke.sh`.
- Inspect screenshots and test the changed behavior locally before sharing a build.
- Reuse the cached JOSM dependency. Do not upload an artifact merely to move it between local test steps.
- Preserve uncommitted user changes and keep evidence of local tests with the PR.

## Evidence retention

Manual-run diagnostic artifacts expire after seven days. Release binaries belong in a deliberate release, not a growing stack of CI artifacts. Retain an exceptional diagnostic longer only with a stated reason, owner and expiry.
