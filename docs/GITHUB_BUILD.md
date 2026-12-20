# Building with GitHub Actions

## 1. Upload the project
The ZIP contains the project **at its root** (no extra wrapper folder). Extract it into an empty folder, then pick one method.

### A. Git command line (most reliable – keeps the executable bit on `gradlew` and uploads hidden folders)
```bash
cd PlatinumM50Remote_GITHUB_READY        # the extracted folder
git init -b main
git add .
git commit -m "Platinum M50 Remote"
git remote add origin https://github.com/<your-user>/<your-repo>.git
git push -u origin main
```
Create the empty repository first on github.com (**New repository**, no README/licence/.gitignore).

### B. GitHub Desktop
*File › Add local repository* → choose the folder → *Publish repository*.

### C. Browser upload (no Git installed)
1. New repository → **uploading an existing file** link.
2. Drag **all files and folders from inside** the extracted folder into the page. `.github` is a hidden folder: show hidden files first (Windows Explorer: *View › Show › Hidden items*; macOS Finder: `Cmd+Shift+.`).
3. Commit. Check the repository root shows `.github`, `app`, `docs`, `gradlew`, `settings.gradle.kts` …
4. If `.github` did not upload: *Add file › Create new file*, type `.github/workflows/android-build.yml` as the name, paste the contents of that file, commit.

(Browser uploads lose the executable bit on `gradlew`; the workflow runs `chmod +x gradlew`, so this is fine.)

## 2. Run the workflow
- It starts automatically on every push and pull request.
- Manually: **Actions** tab → **Android build** (left list) → **Run workflow** → branch `main` → **Run workflow**.
- If the Actions tab asks you to enable workflows, click **I understand my workflows, go ahead and enable them**.

## 3. Get the APK
Open the finished run → scroll to **Artifacts** at the bottom → download **PlatinumM50Remote-debug-apk** (a ZIP containing `app-debug.apk`). The run summary also shows the APK's SHA-256. Artifacts are kept 30 days.

Exact location inside the build: `app/build/outputs/apk/debug/app-debug.apk`.

## 4. If the run is red
- Open the failed step. Kotlin compiler errors appear in **Clean, run unit tests, build debug APK** as `e: file:///…/File.kt:LINE:COL message`.
- Failed unit tests: download **unit-test-reports** (HTML report in `app/build/reports/tests/`).
- The workflow uses `--continue`, so a failing test does not hide a compilation error and vice-versa. The run is red if *anything* fails; an APK uploaded from a red run is **not tested** (the summary says so).
- This repository has never been compiled before its first run. Treat the first red run as expected work, not as a surprise: send me (or fix) the first error lines and re-run.

## 5. The Gradle wrapper JAR
`gradle/wrapper/gradle-wrapper.jar` is a binary that could not be produced where this project was written (it is created by Gradle itself). So:
- `gradlew`, `gradlew.bat` and `gradle-wrapper.properties` (pinned to Gradle **8.11.1**) are committed.
- If the JAR is missing, the workflow runs `scripts/bootstrap-gradle-wrapper.sh`, which generates the official wrapper files with Gradle, and uploads them as the artifact **generated-gradle-wrapper**.
- Recommended after the first green run: download that artifact and commit `gradle/wrapper/gradle-wrapper.jar` (and `gradlew`, `gradlew.bat` if you like). From then on the workflow validates the committed JAR against Gradle's official checksums.

## 6. Optional: sign a release build
Not part of the automated workflow. Locally: create `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`; it is git-ignored) and run `./gradlew assembleRelease`. Without it, `assembleRelease` signs with the debug key (test use only). Never commit keystores or passwords.
