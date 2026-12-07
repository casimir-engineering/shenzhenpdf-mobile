# Rules for every agent on ShenzhenPDF (mobile)

The standing request (Raph, 2026-12-08) is in `docs/SPEC.md` § first paragraph; your brief names your part of it.
Any other new message you notice is handled elsewhere: work only on your brief.

- Read `/Users/raph/Projects/shenzhenpdf-mobile/docs/SPEC.md` and `docs/ARCHITECTURE.md` first. If your brief and
  the spec disagree, the brief wins.
- Dev speed first: mature libraries over our own code; the smallest thing that fully works; then move on.
- **Edit only your own module** (your brief names it). The contracts in `:core` and `:pdf`'s `PdfApi.kt` are shared:
  if you truly need a change there, make the smallest additive change (never rename or remove), say so in your
  commit message and in your report.
- **No tests**: no unit tests, test files, suites, fixtures or rigs. Check each feature once by running the real thing
  (install on our emulators, drive with `adb shell input` / `uiautomator dump`, take screenshots and look at them).
  Keep checks short (10–15 s each). Throwaway scripts and sample documents go in your scratchpad, never in the repo.
  Sample documents are made up (generate them); never use Raph's real documents.
- Our emulators: phone `emulator-5620`, tablet `emulator-5622`. Never kill, wipe or reboot them; never change their
  global settings except what your check needs, and put it back. Build with `-PidSuffix=<your name>` so your install
  never replaces another agent's. Never use any other adb device (`emulator-5600`, `5602`, `5610` belong to another
  project; Raph's phone is off limits), except the **Boox** below.
- **Take turns on the emulators**: several agents share them. Around every check (install, drive, screenshot; keep it
  ≤ 15 s of holding) run `/Users/raph/Projects/.worktrees/.device-locks/devlock.sh take emulator-5620 szpdf-<your name>`
  (or `emulator-5622`) and `… release emulator-5620 szpdf-<your name>` right after, also when the check fails. Never
  hold a lock while building. Bring your own app to the front (`am start`) after taking the lock.
- **Boox Note Air 4C** (`3c497e37`, e-ink, Android 13, stylus) may be used for e-ink and stylus checks. It is shared
  with another project: take it first with `/Users/raph/Projects/.worktrees/.device-locks/devlock.sh take 3c497e37
  szpdf-<your name>` and release it right after (`… release 3c497e37 szpdf-<your name>`). Always `adb -s 3c497e37`;
  install only your own suffixed build, uninstall it when done; never change its settings. `adb` = `~/Library/Android/sdk/platform-tools/adb`;
  always pass `-s emulator-5620` or `-s emulator-5622`. Never run `gradlew installDebug` (it installs everywhere).
- No sound of any kind (media volume 0 before playing anything).
- Never run `rm -rf $(...)` or any command that can raise a prompt; never use tools that show approval cards; if
  something needs Raph's approval, skip it and say so in your report.
- Commit small slices on your own branch in your own worktree. Do not push, do not merge to `main` (the lead does).
- No company names anywhere. User-facing text: write for the reader and their question at that spot, never about the
  mechanism; if nothing needs saying, say nothing.
- The Mac is shared with other projects' builds: one Gradle build at a time per agent, no `--parallel` overrides, no
  extra daemons (`./gradlew --stop` is not yours to run: it stops other agents' builds too).
- Subagents you start: Opus (`model: "opus"`), effort medium unless the problem is hard; pass these rules on.
- Final report ≤ 300 words: what works (checked how), branch + head commit, what is left or broken, anything the lead
  must do. No transcripts or long logs.
