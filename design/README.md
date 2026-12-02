# RunNote Design

RunNote 跨平台设计语言的**单一事实来源**，为 Web 之外的原生客户端（Kotlin + Jetpack Compose 的 Android，未来的 iOS）准备。共享设计语言、tokens 与资产，不共享 Web 组件实现。

```text
design/
├── tokens/      设计令牌：tokens.json（primitive + semantic）、themes/light|dark.json、JSON Schema、Web 对照 tokens.css、生成器
├── specs/       foundations、components、cross-platform、android-acceptance
├── assets/      logo/、icons/（28 个 SVG）、maps/（MapLibre 样式）、生成器
└── reference/   Web 参考截图（100 张页面 + 29 张组件裁剪）、manifest、捕获脚本
```

从 [specs/README.md](specs/README.md) 开始读。

- 基线：`main @ 4f4892c`（v2.7.2，2026-12-02；应用代码与 b049420 相同，参考截图多数在 b049420 拍摄，见 manifest）。所有值来自现有 Web 实现并标注 `file:line`；Web 中不一致之处记录为「现状差异」，本目录不修改 Web。
- Web 实现规范仍在 [`docs/design-system/`](../docs/design-system/README.md)。
- 生成与校验：

```bash
python3 design/tokens/tools/build_tokens.py --check
python3 design/assets/tools/build_assets.py --check
python3 design/reference/capture/manifest.py   # 由 screenshots/manifest.json 重新生成 manifest.md
```
