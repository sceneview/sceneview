<!-- category: CI -->
- The 44 render tests of `sceneview` read their pixels back in CI, where they had always been skipped. Eight of them painted one face of a cube and measured another, or exposed a sunlit scene as a dark room ([#5100](https://github.com/sceneview/sceneview/issues/5100)).
