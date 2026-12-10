<!-- category: Docs -->
- **README: the toolchain floor and the fallback, up front.** 4.x needs AGP 9.4+, compileSdk 37 and Kotlin 2.3+; on AGP 8, compileSdk 36 or Kotlin 2.2, use 4.18.0, same API. 2.2.1 and older are not a fallback: their Filament is not 16 KB aligned, and Google Play blocks app updates that ship it from 1 February 2027.
