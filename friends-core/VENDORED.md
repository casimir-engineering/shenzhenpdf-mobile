# Vendored: Shenzhen Friends for Android

`:friends-core` is Shenzhen Friends' Android half, copied unchanged from the Shenzhen apps monorepo
(`casimir-engineering/shenzhen-apps`, folder `apps/pdf/portable/friends`). Never edit what is under `src/main`:
refresh it with the script instead. `friends.lock` names the exact monorepo commit and the hashes of what was copied.

| Here | From the monorepo | Licence |
|---|---|---|
| `src/main/java/com/shenzhen/friends`, `app/shenzhen/friends/{nearby,notify}` | `friends/tauri/android/src/main/java` (the Kotlin half of the Tauri plugin) | GPL-3.0-or-later, as the monorepo |
| `src/main/java/app/tauri`, `androidx/appcompat` | `friends/android/shim` (the part of Tauri's Android API the Kotlin half uses) | Apache-2.0 or MIT (Tauri), `licenses/Tauri-plugins-LICENSE-*.txt` |
| `src/main/java/app/shenzhen/friends/embed` | `friends/android/embed` (`SZFriends`, the facade the app calls) | GPL-3.0-or-later |
| `src/main/res`, `src/main/AndroidManifest.xml`, `consumer-rules.pro` | `friends/tauri/android/src/main/{res,AndroidManifest.xml}`, `friends/tauri/android/consumer-rules.pro` + `friends/android/consumer-rules.pro` | GPL-3.0-or-later |
| `src/main/jniLibs/arm64-v8a/libszfriends_android.so` | built by `friends/core-rs/tools/android-so.sh` (the Rust core and its JNI bridge) | GPL-3.0-or-later; the third-party code inside it is listed with its licences in `licenses/ACKNOWLEDGEMENTS.txt` |
| `../friends/src/main/assets/friends-panel/` | Shenzhen 3D's React Friends panel (`apps/3d/src/friends`), built with `../friends/panel/` as its page | GPL-3.0-or-later |

Current copy: monorepo commit `bf98d9c48eba2844d31f3a2d68617b8cff2bfea4` (branch `friends/szfiles-android`), Friends
helper build 26120464. It is the same commit SZ Files mobile vendors.

## Refresh

```sh
friends-core/update-friends.sh [--no-so-build] <monorepo checkout>
```

The checkout must be clean; the script copies the sources, builds (or, with `--no-so-build`, takes the already built)
arm64-v8a library, copies the licence notices, builds the panel from `friends/panel/` with the monorepo's `apps/3d`
Node dependencies, and rewrites `friends.lock`. Its header says what it needs. See the monorepo's
`apps/pdf/portable/friends/docs/android-embedding.md` for how the app uses all this.
