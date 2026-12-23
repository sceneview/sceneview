<!-- category: Fixed -->
- **The App Store upload reads its certificate on the Xcode 27 image ([#5975](https://github.com/sceneview/sceneview/pull/5975)).** That image puts OpenSSL 4 first, which cannot read the older encryption of the P12 file, so the upload stopped with "P12 password verification failed". The check now uses the `openssl` that ships with macOS.
