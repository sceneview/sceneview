<!-- category: Tests -->
- **iOS UI tests no longer fail on one slow query ([#6008](https://github.com/sceneview/sceneview/pull/6008)).** On a busy runner a single accessibility query can outlast the whole wait, so the nightly reported the photo's **Share** button as missing while it was on screen. Every wait now checks the screen once more when its time is up.
