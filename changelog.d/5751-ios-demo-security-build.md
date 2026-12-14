<!-- category: Security -->
- **iOS demo 4.69.9, a security-only build.** 4.69.8 shipped before #5515 and still carried the Sketchfab token; 4.69.9 is built from main, where Sketchfab goes through the server proxy, so the token can be revoked. DEPRECATION.md records 4.69.9 as the last App Store build. The SDK is unchanged.
