# RtfParserKmp (vendored)

The RTF syntax reader used by `com.folenzo.app.engine.extract.RtfReader`.

- Source: RtfParserKmp by Darkrock Studios (https://github.com/Darkrock-Studios/RtfParserKmp),
  a Kotlin port of RTFParserKit by Jon Iles. Apache License 2.0: see `LICENSE` and `NOTICE` here.
- Copied: the `commonMain` sources of the `rtf-core` and `rtf-reader` modules, unchanged, from the
  `main` branch as uploaded to the folenzo project on 18 Dec 2026 (published as 1.1.0 on Maven Central).
- Why copied instead of a Gradle dependency: the published 1.1.0 jars are compiled with Kotlin 2.4, and
  folenzo builds with Kotlin 2.2, which cannot read them.
- One change: `parser/standard/DecodeBytes.kt` had an `expect` function for each platform; the JVM
  version is written in place (`platformDecodeBytes`), since the engine is a plain JVM module.
