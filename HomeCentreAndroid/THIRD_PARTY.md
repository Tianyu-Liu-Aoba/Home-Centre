# Third-party sources

Home Centre 0.11 is a private prototype. The two native libraries are loaded only by the receiver feature. Their Android activity, widgets and session lifecycle are part of Home Centre. The original APKs are unnecessary at runtime.

## Recipe imports

[ML Kit Text Recognition for Android](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) supplies the bundled Chinese and Latin text recogniser (`com.google.mlkit:text-recognition-chinese:16.0.1`). The recipe importer runs it locally on photos and rendered PDF pages when embedded text is unavailable.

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

The Kotlin files under `app/src/main/java/io/github/seancheung/airplayer` come from the matching bridge, renderer, UI and discovery packages. Home Centre adds discovery callbacks to NsdServiceManager. The standalone app's boot, update, service and overlay features are excluded. Home Centre uses a local device identifier, enables password-free one-off and persistent listening and reads track details and cover art from the native callbacks.

The release asset `app-release.apk` has SHA-256 `4f5c8d86d8bc460c15016e9c03ca92c423f8410a81221582287c3aa2bc9bba61`. Its unmodified libraries are `libairplay_native.so`, `libcrypto.so` and `libc++_shared.so`. The [upstream native dependencies](https://github.com/seancheung/airplayer/blob/374f2545fbb0927c566921e76a03c68827dc93a1/.gitmodules) include UxPlay, libplist, OpenSSL build tooling and ALAC.

Before distributing a combined build, review [GPLv3 section 6](https://www.gnu.org/licenses/gpl-3.0.html#section6), arrange GPL-compatible terms, supply the complete corresponding source including native dependencies and build instructions, and review all required third-party notices. This workspace does not include a full native source distribution.

## OpenChromecast

[OpenChromecast 1.2.1 source](https://github.com/yukarikaname/openchromecast/tree/6555b16ff4c7ed2df6c87b85d69ab87166625335) · [MIT](app/src/main/assets/licences/openchromecast.txt) · [release](https://github.com/yukarikaname/openchromecast/releases/tag/v1.2.1)

The release asset `openchromecast-android.apk` has SHA-256 `d2dccb8f3ace40741abecb8da59e85a3d145d95c612db8b76306375e6ec363f5`. Home Centre uses its unchanged `libopenchromecast.so`, the JNI declarations and an adapted ReceiverPlayer. Adaptations include background playback, deterministic native library loading, an HTTPS-only network data source, user-visible failures and playback cleanup. The app does not claim Google Cast certification.

For both releases, the files under `lib/<abi>/` were copied to `app/src/main/jniLibs/<abi>/` for `arm64-v8a` and `x86_64`. When updating a release, verify APK signatures and hashes, match Kotlin source to the release, preserve JNI package and callback names and rerun the device receiver tests. Test with an actual sender on the target Wi-Fi network as well.

## IBM Plex

[IBM Plex](https://github.com/IBM/plex) supplies static Regular, Medium, SemiBold and Bold TrueType fonts from `packages/plex-{sans,serif}/fonts/complete/ttf`. The fonts are bundled unmodified under `app/src/main/res/font`. The SIL Open Font License texts for [Sans](app/src/main/assets/licences/plex-sans.txt) and [Serif](app/src/main/assets/licences/plex-serif.txt) ship in the app.
