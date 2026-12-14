## Summary
<!-- Short description of the change -->

## Type
<!-- Check one -->
- [ ] Bug fix
- [ ] New feature
- [ ] Refactor / cleanup
- [ ] Documentation
- [ ] Build / CI
- [ ] Other

## Testing done
<!-- How was this tested? Device/emulator, test cases, manual verification -->

## Checklist

- [ ] Reviewed for threading, Compose API and style (`/sceneview-contrib:review` in Claude Code)
- [ ] KDoc updated for changed public APIs, `llms.txt` updated if signatures changed
- [ ] Tests added for new behaviour
- [ ] `./gradlew :sceneview:assembleDebug :arsceneview:assembleDebug` passes
- [ ] Filament materials recompiled (if `.mat` files changed)
- [ ] Minimal diff — no unrelated reformatting

> **AI-assisted contributions welcome.**
> Claude Code users can install the `sceneview-contrib` plugin (see CONTRIBUTING.md) for a guided workflow.
> MCP server: `npx -y sceneview-mcp` — gives Claude full SceneView API context.
