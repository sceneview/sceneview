<!-- category: Fixed -->
- **iOS scene recording preserves existing captures.** Directory destinations are refused, MP4 encoding uses a sibling temporary file, and the destination is replaced atomically only after successful finalization. Failed recordings and recordings without frames leave the previous file intact.
- **iOS demo screen recording stops after a delayed start when the last demo closes.** The pending stop survives ReplayKit startup and is cancelled if another demo screen appears.
