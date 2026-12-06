# DG GX Works Viewer

Standalone Android viewer for Mitsubishi PLC program exports.

## Build
- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21
- Gradle 8.9
- JDK 17
- Android SDK 35, minSdk 26

Run the "Build DG GX Works Viewer APK" workflow in GitHub Actions.

## Roadmap
1. Import CSV, TXT, LST and IL exports from GX Works2/3.
2. Parse Mitsubishi instructions and comments.
3. Render Ladder with zoom and pan.
4. Project Explorer and Device Monitor.
5. Investigate native GXW/GX3 decoding separately; direct support is not assumed until validated.

Application ID: com.dgautomation.gxworksviewer
