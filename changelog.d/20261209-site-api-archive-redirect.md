<!-- category: Fixed -->
- **Website: links to an older API reference version keep working.** sceneview.dev hosts `latest` and the last minor releases only; the 404 page sends any `/api/sceneview/<version>/` link to the same page of the current reference, or, when that page is gone, links the current reference and the version's javadoc JAR on Maven Central.
