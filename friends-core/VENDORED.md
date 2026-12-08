# Vendored: Shenzhen Friends for Android

`:friends-core` is Shenzhen Friends' Android half, copied unchanged from the Shenzhen apps monorepo
(`casimir-engineering/shenzhen-apps`, folder `apps/pdf/portable/friends`). Never edit what is here:
refresh it with the script instead. `friends.lock` names the exact monorepo commit and the hashes of what was copied.

| Here | From the monorepo | Licence |
|---|---|---|
| `src/main/java/com/shenzhen/friends`, `app/shenzhen/friends/{nearby,notify}` | `friends/tauri/android/src/main/java` (the Kotlin half of the Tauri plugin) | GPL-3.0-or-later, as the monorepo |
| `src/main/java/app/tauri`, `androidx/appcompat` | `friends/android/shim` (the part of Tauri's Android API the Kotlin half uses) | Apache-2.0 or MIT (Tauri), `licenses/Tauri-plugins-LICENSE-*.txt` |
| `src/main/java/app/shenzhen/friends/embed` | `friends/android/embed` (`SZFriends`, the facade) | GPL-3.0-or-later |
| `src/main/java/app/shenzhen/friends/plugin` | `friends/android/plugin` (`FriendsHost`, `FriendsPanel`, `FriendsTheme`, the Send and people sheets) | GPL-3.0-or-later |
| `build.gradle.kts`, `src/main/res`, `src/main/AndroidManifest.xml`, `consumer-rules.pro` | `friends/android/plugin/build.gradle.kts`, `friends/tauri/android/src/main/{res,AndroidManifest.xml}`, the rules of each half | GPL-3.0-or-later |
| `src/main/jniLibs/arm64-v8a/libszfriends_android.so` | built by `friends/core-rs/tools/android-so.sh` (the Rust core and its JNI bridge) | GPL-3.0-or-later; the third-party code inside it is listed with its licences in `licenses/ACKNOWLEDGEMENTS.txt` |
| `src/main/assets/friends-panel/` | Shenzhen 3D's React Friends panel (`apps/3d/src/friends`) on the page in `friends/android/panel` | GPL-3.0-or-later |

`friends.lock` names the monorepo commit and the Friends helper build number of the current copy.

## Refresh

From a clean monorepo checkout at the commit to take:

```sh
apps/pdf/portable/friends/android/tools/vendor.sh [--no-so-build] <this repository>/friends-core
```

Its header says what it needs. The monorepo's `apps/pdf/portable/friends/docs/ANDROID-PLUGIN.md` says how the app
uses the module and which theme values it can set.
