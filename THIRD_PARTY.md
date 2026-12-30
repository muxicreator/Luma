# Third-party components

## Files in the source tree

| Component | Upstream and terms | Local copy |
| --- | --- | --- |
| SFace quantized face recognition model | [OpenCV Zoo](https://github.com/opencv/opencv_zoo/tree/main/models/face_recognition_sface) · [Apache-2.0](app/src/main/assets/SFACE-LICENSE) | The upstream file `face_recognition_sface_2021dec_int8.onnx` is stored unchanged as `app/src/main/assets/sface.onnx`. |
| Gradle Wrapper 9.1.0 | [Gradle](https://github.com/gradle/gradle/tree/v9.1.0) · [Apache-2.0](https://github.com/gradle/gradle/blob/v9.1.0/LICENSE) | `gradlew`, `gradlew.bat` and `gradle/wrapper/gradle-wrapper.jar` |

The SFace model has SHA-256 `2b0e941e6f16cc048c20aee0c8e31f569118f65d702914540f7bfdc14048d78a`. See [Gradle release checksums](https://gradle.org/release-checksums/) to verify the wrapper and distribution.

## Android dependencies

The Android build resolves these dependencies from the repositories in `settings.gradle`. The root license covers Luma's own code. It does not change third-party SDK or model licenses.

| Artifact | Version | Function | Upstream |
| --- | --- | --- | --- |
| `com.google.mlkit:image-labeling` | 17.0.9 | On-device image labeling | [ML Kit terms](https://developers.google.com/ml-kit/terms) |
| `com.google.mlkit:face-detection` | 16.1.7 | Face detection, landmarks and expressions | [ML Kit terms](https://developers.google.com/ml-kit/terms) |
| `com.microsoft.onnxruntime:onnxruntime-android` | 1.22.0 | Local SFace inference | [ONNX Runtime license](https://github.com/microsoft/onnxruntime/blob/v1.22.0/LICENSE) |

The Google ML Kit SDKs are used under Google's terms. See the [Android data disclosure](https://developers.google.com/ml-kit/android-data-disclosure) for their diagnostics. Run `./gradlew :app:dependencies --configuration debugRuntimeClasspath` to inspect the complete dependency tree.
