# Third-party sources

Home Centre’s own code is covered by the [GNU General Public License, version 3](../LICENSE). This page identifies bundled components and their upstream licences. The 0.12 release includes the matching Home Centre source and the native sources described below.

## Recipe imports

[Tesseract4Android 4.9.0](https://github.com/adaptech-cz/Tesseract4Android/tree/15c534717b1cb58261b58d4e4c1200c7f81f668c) supplies the bundled offline OCR engine under [Apache 2.0](app/src/main/assets/licences/tesseract4android.txt). Its source tree includes Tesseract, Leptonica, libjpeg and libpng and their licence notices. The English, Simplified Chinese and Traditional Chinese models come from [tessdata_best 4.1.0](https://github.com/tesseract-ocr/tessdata_best/tree/e2aad9b983032bb1beff9133104a67cdbb87ca4d) under [Apache 2.0](app/src/main/assets/licences/tessdata.txt). The recipe importer uses the recogniser on photos and rendered PDF pages when embedded text is unavailable.

[RecipeMht.kt](app/src/main/java/dev/homecentre/RecipeMht.kt) uses Apache James Mime4j Core (`org.apache.james:apache-mime4j-core:0.8.12`) to read MIME parts from MHT and MHTML web archives. The recipe importer uses jsoup (`org.jsoup:jsoup:1.22.1`) to parse the HTML.

## Local face recognition

CameraX 1.5.2 supplies the preview and analysis frames. [OpenCV Android 4.12.0](https://github.com/opencv/opencv/tree/4.12.0) runs both networks. Both libraries use Apache 2.0. The unmodified ONNX assets come from [OpenCV Zoo at 48b10fa](https://github.com/opencv/opencv_zoo/tree/48b10fa505aeb51fbd127fc60a5c660040e823b7/models).

| Asset | Licence | SHA-256 |
| --- | --- | --- |
| face_detection_yunet_2023mar.onnx | [MIT](app/src/main/assets/licences/face_detection_yunet.txt) | `8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4` |
| face_recognition_sface_2021dec.onnx | [Apache 2.0](app/src/main/assets/licences/face_recognition_sface.txt) | `0ba9fbfa01b5270c96627c4ef784da859931e02f04419c829e83484087c34e79` |

The instrumentation test APK includes the [public-domain NASA astronaut portrait](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.astronaut) from [scikit-image 0.25.2](https://github.com/scikit-image/scikit-image/blob/v0.25.2/skimage/data/astronaut.png). The tablet app excludes this fixture.

## Wallpaper palette

[Material Components for Android 1.12.0](https://github.com/material-components/material-components-android/tree/1.12.0) supplies colour quantisation and HCT schemes under [Apache 2.0](https://github.com/material-components/material-components-android/blob/1.12.0/LICENSE). Dux Shell's option names inform the selector. Home Centre implements the selection and Smart rules locally.

## AirPlayer

[AirPlayer 0.3.0 source](https://github.com/seancheung/airplayer/tree/374f2545fbb0927c566921e76a03c68827dc93a1) · [GPLv3](app/src/main/assets/licences/airplayer.txt) · [release](https://github.com/seancheung/airplayer/releases/tag/v0.3.0)

Home Centre 0.12 adapts Kotlin files from the bridge, renderer, UI and discovery packages under `app/src/main/java/io/github/seancheung/airplayer`. The adaptations add discovery callbacks to NsdServiceManager, supply Home Centre’s session lifecycle, and read track details and cover art from the native callbacks.

The release asset `app-release.apk` has SHA-256 `4f5c8d86d8bc460c15016e9c03ca92c423f8410a81221582287c3aa2bc9bba61`. Its unmodified libraries are `libairplay_native.so`, `libcrypto.so` and `libc++_shared.so`. The [upstream native dependencies](https://github.com/seancheung/airplayer/blob/374f2545fbb0927c566921e76a03c68827dc93a1/.gitmodules) include UxPlay, libplist, OpenSSL build tooling and ALAC.

The matching source archive includes AirPlayer and the pinned UxPlay, libplist, OpenSSL build tooling and ALAC trees. It also includes OpenSSL [3.4.4](https://github.com/openssl/openssl/tree/565bdcc41bbf89fcbaf962636469332689f0c9fd), the version selected by AirPlayer’s CMake configuration.

## OpenChromecast

[OpenChromecast 1.2.1 source](https://github.com/yukarikaname/openchromecast/tree/6555b16ff4c7ed2df6c87b85d69ab87166625335) · [MIT](app/src/main/assets/licences/openchromecast.txt) · [release](https://github.com/yukarikaname/openchromecast/releases/tag/v1.2.1)

The release asset `openchromecast-android.apk` has SHA-256 `d2dccb8f3ace40741abecb8da59e85a3d145d95c612db8b76306375e6ec363f5`. Home Centre uses its unchanged `libopenchromecast.so`, the JNI declarations and an adapted ReceiverPlayer. Adaptations include background playback, deterministic native library loading, an HTTPS-only network data source, user-visible failures and playback cleanup. The app does not claim Google Cast certification.

For both releases, the files under `lib/<abi>/` were copied to `app/src/main/jniLibs/<abi>/` for `arm64-v8a` and `x86_64`. When updating a release, verify APK signatures and hashes, match Kotlin source to the release, preserve JNI package and callback names and rerun the device receiver tests. Test with an actual sender on the target Wi-Fi network as well.

## Rebuild the release

Download the source archive from the same [release page](https://github.com/Tianyu-Liu-Aoba/Home-Centre/releases) as the APK. It contains the tagged Home Centre tree under `home-centre/` and native dependency source under `dependencies/`.

1. Build AirPlayer from `dependencies/airplayer` on Linux with JDK 21, Android SDK 35, NDK `27.0.12077973` and CMake `3.22.1`. The archive already contains the submodules at the upstream release’s revisions. Run `./gradlew assembleRelease` and take `libairplay_native.so`, `libcrypto.so` and `libc++_shared.so` from its APK for `arm64-v8a` and `x86_64`. The upstream CMake tooling uses Perl, Make and the NDK to build OpenSSL. See the bundled AirPlayer README and its `.github/workflows/apk.yml` for the upstream build configuration.
2. Build OpenChromecast from `dependencies/openchromecast` using the Android procedure in `docs/BUILDING.md`. The upstream release uses NDK `29.0.14206865` and Rust with the `aarch64-linux-android` and `x86_64-linux-android` targets. Run `android/build-rust.sh` from its root and take `libopenchromecast.so` for both ABIs from `android/app/src/main/jniLibs`.
3. Place those receiver libraries in `home-centre/HomeCentreAndroid/app/src/main/jniLibs` under their matching ABI directories. OpenCV 4.12.0 and Tesseract4Android 4.9.0 are pinned Gradle dependencies. Their native source and build instructions are under `dependencies/opencv` and `dependencies/tesseract4android`. Tesseract4Android’s `:tesseract4android:assembleRelease` uses NDK `27.2.12479018` and CMake `3.22.1`.
4. Run `./gradlew assembleRelease` from `home-centre/HomeCentreAndroid` with JDK 17 and Android SDK 36. Sign the resulting APK with your own Android app signing key before installing it. Android requires the same signing key for an in-place upgrade.

## IBM Plex

[IBM Plex](https://github.com/IBM/plex) supplies static Regular, Medium, SemiBold and Bold TrueType fonts from `packages/plex-{sans,serif}/fonts/complete/ttf`. The fonts are bundled unmodified under `app/src/main/res/font`. The SIL Open Font License texts for [Sans](app/src/main/assets/licences/plex-sans.txt) and [Serif](app/src/main/assets/licences/plex-serif.txt) ship in the app.
