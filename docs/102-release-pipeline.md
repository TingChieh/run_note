# 版本管理与自动化发布流水线

本文档说明 RunNote 的 Web / App 双流独立版本来源、语义化版本（SemVer）规范、Android 单调 `versionCode` 规则、`CHANGELOG.md` 维护要求、GitHub Secrets 签名配置与 `web-v*` / `app-v*` 分流自动发布流水线，以及非 Docker 原生部署的协同流程。

---

## 1. 历史演进与版本分流背景

- **早期基线（`2.6.0` 及以前）**：仓库中无历史 Git tag 或 GitHub Release，`backend/pyproject.toml`、`frontend/package.json`、`android/native/app/build.gradle` 停留在 `2.6.0`（PR #152，commit `0212004`，`versionCode = 20600`）。
- **统一版本阶段（`v2.7.0`–`v2.8.0`）**：引入单一根目录 `VERSION`、预发布 SemVer 支持、单调 `versionCode`、`CHANGELOG.md` 与 `v*` 标签自动发布流水线（`2.7.4` 起 Android 正式产物切换为 `android-native/` 原生客户端）。`v2.8.0` 为最后一个合并发布的历史标签（保留只读历史记录，不再重推或覆盖）。
- **双流独立阶段（`2.8.0` 之后）**：Web/服务端与 Android 原生客户端演进节奏不同，自 `2.8.0` 基线起拆分为两条完全独立的版本流（均从 `2.8.0` 起步）：
  1. **Web 流（`versions/web`，标签 `web-vX.Y.Z`）**：`frontend/`、`backend/` 与原生服务端发布包（`infra/native/ops/build-release.sh` 产出的 `run-note-*.tar.gz`）。
  2. **App 流（`versions/app`，标签 `app-vX.Y.Z`）**：`android-native/` 原生 Android 客户端（`versionName` 与单调 `versionCode`）及签名的正式 APK 产物；遗留 `capacitor/` 工程同步跟随 App 流保持一致。

---

## 2. 独立版本源与 SemVer 规则

### 2.1 双流事实源与同步清单

仓库根目录 [`versions/web`](../versions/web) 与 [`versions/app`](../versions/app) 分别为 Web 流与 App 流的唯一事实源，由 [`scripts/version.py`](../scripts/version.py) 分流读写、校验与同步：

#### Web 流（`versions/web`）

| 文件 | 角色 | 校验机制 |
| --- | --- | --- |
| `versions/web` | Web 唯一事实源（单行 SemVer） | `scripts/version.py check --target web` |
| `backend/pyproject.toml` | 后端打包与运行时读取来源（`/api/v1/admin/version`、`/api/v1/client/capabilities` 的 `server_version`） | `backend/tests/unit/test_version.py` + `scripts/version.py check --target web` |
| `frontend/package.json` | Web 前端包版本 | `backend/tests/unit/test_version.py` + `scripts/version.py check --target web` |
| `RELEASE`（发布包内） | `infra/native/ops/build-release.sh` 从 `versions/web` 写入服务端发布包根目录（`version=<web_semver>`） | `release.yml`（`gate-infra-and-server-bundle`） |

#### App 流（`versions/app`）

| 文件 | 角色 | 校验机制 |
| --- | --- | --- |
| `versions/app` | App 唯一事实源（单行 SemVer） | `scripts/version.py check --target app` |
| `android-native/app/build.gradle.kts` | 原生 Android 客户端构建时直接读取 `versions/app` 生成 `versionName` 与单调 `versionCode` | `android-native/.../ServerUrlPolicyTest.kt` + `release.yml` `aapt2` 校验 |
| `capacitor/package.json` | 遗留 Capacitor Android 工程包版本（不发布，与 App 流同步） | `backend/tests/unit/test_version.py` + `scripts/version.py check --target app` |
| `capacitor/native/app/build.gradle` | 遗留 Capacitor Android `versionName` 与单调 `versionCode` | `capacitor/.../ServerUrlPolicyTest.kt` + `test_version.py` + `scripts/version.py check --target app` |
| `frontend/vite.mobile.config.ts` | 遗留移动端离线包构建读取 `versions/app` 注入 `__RUNNOTE_APP_VERSION__` | `pnpm build:mobile` |
| `backend/app/modules/mobile_auth/service.py` | `MIN_MOBILE_APP_VERSION` 最低客户端门槛，仅约束 App 流（`versions/app >= MIN_MOBILE_APP_VERSION`），允许 Web/Backend 版本独立演化 | `scripts/version.py check --target app` |

`android-native/` 签名仍沿用 `RUNNOTE_KEYSTORE_PATH` / `RUNNOTE_KEYSTORE_PASSWORD` / `RUNNOTE_KEY_ALIAS` / `RUNNOTE_KEY_PASSWORD`（环境变量、Gradle `-Prunnote.keystore.*` 或 git 忽略的 `android-native/keystore.properties`），`release.yml` 以 `-Prunnote.serverUrl` 传入 `ANDROID_RELEASE_SERVER_URL`。

> 漂移隔离原则：更新 `versions/web`（或执行 `--target web`）不会修改或校验 App 声明，反之亦然；Web 与 App 可以完全独立地递增版本号。`MIN_MOBILE_APP_VERSION` 仅与 `versions/app` 比较，Web 版本可高于或低于 `MIN_MOBILE_APP_VERSION`。
>
> 预存在遗留说明：`frontend/src/mobile-routes/+page.svelte` 与 `frontend/src/mobile-routes/login/+page.svelte` 中保留了 `__RUNNOTE_APP_VERSION__` 未定义时的 `'2.6.0'` 兜底字面量；该兜底不参与正常构建（`pnpm build:mobile` 通过 `frontend/vite.mobile.config.ts` 从 `versions/app` 注入 `__RUNNOTE_APP_VERSION__`）。

### 2.2 支持的 SemVer 格式、版本递增策略与单调 Android `versionCode`

- **版本递增策略**：
  - **Patch（`2.6.1`、`2.6.2` … `2.6.10`，上限 `99`）**：用于日常小更新与缺陷修复；无需在 `.9` 之后强行跳到下一个 minor，待确有次版本功能更新时再进入 `2.7.0` 或更高。
  - **Minor（`2.7.0` … `2.10.0`、`2.11.0` … `2.99.0`，上限 `99`）**：用于向后兼容的功能更新，不限制为 `0–9`；**严禁把 `2.10.0` 归一化或误写为 `2.1.0`，也严禁补零（如 `2.010.0`、`2.6.010` 均会被校验脚本拒绝）**。
  - **Major（`3.0.0` 等，上限 `209`）**：仅在真正的大版本演进或破坏性变更时递增。
  - **预发布后缀（`-(alpha|beta|rc).N`，`1 <= N <= 99`）**：用于同一目标版本的预发布验证，在排序与 Android `versionCode` 上严格单调递增并小于对应正式版。
- **允许格式**：
  - 正式版：`MAJOR.MINOR.PATCH`（例：`2.6.10`、`2.7.0`、`2.10.0`、`2.99.0`）
  - 预发布：`MAJOR.MINOR.PATCH-(alpha|beta|rc).N`（例：`2.7.0-alpha.1`、`2.10.0-beta.2`、`2.99.0-rc.1`）
- **数值边界**（确保不超过 Android / Google Play `2,100,000,000` 上限）：
  - `0 <= MAJOR <= 209`、`0 <= MINOR <= 99`、`0 <= PATCH <= 99`、`1 <= N <= 99`（严格禁止前导零如 `2.010.0`、`2.6.01`，禁止 `.0` 如 `alpha.0`）。
- **单调递增 `versionCode` 公式**：

```text
versionCode = MAJOR * 10_000_000 + MINOR * 100_000 + PATCH * 1_000 + STAGE_CODE

STAGE_CODE:
  alpha.N -> 100 + N  (101..199)
  beta.N  -> 200 + N  (201..299)
  rc.N    -> 300 + N  (301..399)
  final   -> 999
```

典型升级链路与边界值对照（严格单调递增，覆盖历史 `20600`）：

| SemVer | Android `versionName` | Android `versionCode` | GitHub Release 类型 |
| --- | --- | --- | --- |
| `2.6.0`（历史旧规则） | `2.6.0` | `20600` | （未建 Release） |
| `2.6.1` | `2.6.1` | `20601999` | Latest Release |
| `2.6.9` | `2.6.9` | `20609999` | Latest Release |
| `2.6.10-rc.1` | `2.6.10-rc.1` | `20610301` | Prerelease |
| `2.6.10` | `2.6.10` | `20610999` | Latest Release |
| `2.7.0-alpha.1` | `2.7.0-alpha.1` | `20700101` | Prerelease |
| `2.7.0-beta.1` | `2.7.0-beta.1` | `20700201` | Prerelease |
| `2.7.0-rc.1` | `2.7.0-rc.1` | `20700301` | Prerelease |
| `2.7.0` | `2.7.0` | `20700999` | Latest Release |
| `2.9.10` | `2.9.10` | `20910999` | Latest Release |
| `2.10.0-alpha.1` | `2.10.0-alpha.1` | `21000101` | Prerelease |
| `2.10.0` | `2.10.0` | `21000999` | Latest Release |
| `2.11.0` | `2.11.0` | `21100999` | Latest Release |
| `2.99.0-rc.1` | `2.99.0-rc.1` | `29900301` | Prerelease |
| `2.99.0` | `2.99.0` | `29900999` | Latest Release |
| `3.0.0-alpha.1` | `3.0.0-alpha.1` | `30000101` | Prerelease |

### 2.3 常用版本命令

```bash
python3 scripts/version.py show                              # 同时查看 Web 与 App 当前版本、标签与 APK 信息
python3 scripts/version.py show --target web                 # 仅查看 Web 版本与标签
python3 scripts/version.py show --target app                 # 仅查看 App 版本、标签、versionCode 与 APK 文件名
python3 scripts/version.py check                             # 独立校验 Web 与 App 各自清单是否漂移
python3 scripts/version.py check --target web                # 仅校验 Web 流（忽略 App）
python3 scripts/version.py check --target app                # 仅校验 App 流与 MIN_MOBILE_APP_VERSION（忽略 Web）
python3 scripts/version.py sync --target web                 # 按 versions/web 同步后端与前端清单
python3 scripts/version.py sync --target app                 # 按 versions/app 同步 Android 遗留清单
python3 scripts/version.py set --target web 2.9.0-rc.1       # 设置 Web 版本并同步 Web 清单
python3 scripts/version.py set --target app 2.8.1            # 设置 App 版本并同步 App 清单
python3 scripts/version.py bump --target web minor           # Web: 2.8.0 -> 2.9.0（不动 App）
python3 scripts/version.py bump --target app patch           # App: 2.8.0 -> 2.8.1（不动 Web）
python3 scripts/version.py bump --target app alpha --base 2.9.0  # App: -> 2.9.0-alpha.1
python3 scripts/version.py validate-tag web-v2.8.0           # 发布前本地校验 Web 标签 + versions/web + CHANGELOG.md
python3 scripts/version.py validate-tag app-v2.8.0           # 发布前本地校验 App 标签 + versions/app + CHANGELOG.md
```

---

## 3. 发布治理原则（强制）

1. **日常开发永不自动发布正式版本**：普通分支推送与 PR 合入只运行 `.github/workflows/ci.yml` 检查，绝不会创建 Git tag 或 GitHub Release。
2. **创建正式标签与发布必须由维护者显式授权**：AI Agent 与自动化脚本不得擅自执行 `git tag`、推送 `web-v*` / `app-v*` 标签或创建 GitHub Release。
3. **标签前缀严格分流**：
   - Web/服务端发布使用 `web-vX.Y.Z`（或预发布 `web-vX.Y.Z-rc.N`）；
   - Android App 发布使用 `app-vX.Y.Z`（或预发布 `app-vX.Y.Z-rc.N`）；
   - `v2.8.0` 作为历史合并发布保留只读有效性（不得重建或重跑工作流），其余未加前缀的 `v*` 标签一律拒绝。
4. **已发布版本与产物不可覆盖**：不得删除重推或覆盖已发布的 `web-v*` / `app-v*` / 历史 `v2.8.0` 标签、GitHub Release 或发布产物；任何发布后问题必须通过**目标流的新补丁版本**修复。`.github/workflows/release.yml` 在 `validate` 与 `publish-*-release` 阶段均会检测目标标签是否已存在 Release 并拒绝覆盖。
5. **失败即阻断，禁止半成品正式发布**：`release.yml` 只有在对应流的全部校验与门禁通过后，才会先创建 `--draft` Release 上传本流资产，校验资产完整非空后再切换为正式发布（`--draft=false`）：
   - `web-v*` 仅运行后端/前端/运维与服务端 tarball 门禁，仅发布服务端发布包（`run-note-*.tar.gz` 与 `.sha256`），不构建也不发布 APK；
   - `app-v*` 仅运行设计令牌/原生 Android 单测与签名 APK 构建/审计（`aapt2`、`audit-apk-permissions.py`、`apksigner verify`、`verify-cert-pin`、`sha256sum -c`），仅发布签名 APK 与 `.sha256`，不构建也不发布服务端 tarball。
   若在创建 Draft 之后、切换正式发布之前发生异常中断，重跑工作流会因检测到该标签已存在 Draft 而拒绝覆盖，此时需先手动删除该未发布的 **Draft**（绝不删除已正式发布的 Release），再重跑工作流。
6. **保持非 Docker 原生部署架构**：Web 与后端生产部署继续沿用 `infra/native/ops/ship.py` + `build-release.sh` + systemd + Caddy + 原生 PostgreSQL/PostGIS（详见 [`docs/66-production-deployment.md`](66-production-deployment.md)），不引入 Docker 或额外包注册中心。

---

## 4. 维护者一次性手动配置指南（签名 / Secrets / 权限）

> **安全红线**：绝不将 `.jks` / `.keystore` / `.p12` / `keystore.properties` / base64 文本提交进仓库或贴入 PR/日志。根目录 `.gitignore` 与 `capacitor/.gitignore` 已阻断相关文件模式，仍需妥善离线备份正式 Keystore。

### 4.1 准备稳定复用的 Android Release Keystore

如果尚未拥有正式签名密钥（若此前已为 `com.tingchieh.runnote` 生成过正式 keystore，**必须继续复用同一 keystore**，否则已安装设备无法覆盖升级）：

```bash
mkdir -p "$HOME/.local/share/runnote-android/keystore"
chmod 700 "$HOME/.local/share/runnote-android/keystore"

keytool -genkeypair -v \
  -keystore "$HOME/.local/share/runnote-android/keystore/runnote-release.jks" \
  -storetype PKCS12 \
  -alias runnote \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -dname "CN=RunNote, OU=Mobile, O=RunNote, C=CN"

chmod 600 "$HOME/.local/share/runnote-android/keystore/runnote-release.jks"
```

记录证书 SHA-256 指纹（不含私钥，可安全归档，并可用于下方 `ANDROID_SIGNING_CERT_SHA256` 签名身份锁定，防止误换 keystore 导致旧装机无法原地升级）：

```bash
LC_ALL=C keytool -list -v \
  -keystore "$HOME/.local/share/runnote-android/keystore/runnote-release.jks" \
  -alias runnote | grep -E "Alias name:|SHA256:"
# 或对已有正式签名 APK 提取：
apksigner verify --print-certs app-release.apk | grep "Signer #1 certificate SHA-256 digest:"
```

生成单行 Base64（直接写入剪贴板或临时受限文件，完成后删除临时文件，勿留在仓库目录）：

```bash
# Linux
base64 -w 0 "$HOME/.local/share/runnote-android/keystore/runnote-release.jks"
# macOS
base64 -i "$HOME/.local/share/runnote-android/keystore/runnote-release.jks" | tr -d '\n'
```

请将 `runnote-release.jks` 与对应口令加密备份到密码管理器和至少一处离线加密介质；一旦丢失，现有设备无法在不卸载的情况下升级。

### 4.2 配置 GitHub Repository Secrets 与证书指纹 Pin

在 GitHub 仓库页面打开 **Settings → Secrets and variables → Actions → Repository secrets**，新增以下 5 项必填 Secrets：

| Secret 名称 | 必填 | 说明 |
| --- | --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 是 | 上一步生成的 `runnote-release.jks` Base64 字符串 |
| `ANDROID_KEYSTORE_PASSWORD` | 是 | Keystore 存储口令（`storePassword`） |
| `ANDROID_KEY_ALIAS` | 是 | 签名密钥别名（如 `runnote`） |
| `ANDROID_KEY_PASSWORD` | 是 | 密钥口令（`keyPassword`；PKCS12 通常与存储口令相同） |
| `ANDROID_RELEASE_SERVER_URL` | 是 | Android Release APK 绑定的生产服务 HTTPS 地址（如 `https://your-runnote-domain.example`，不含尾部 `/`、不得为 `http://` 或环回地址；使用 Secret 避免在公开仓库暴露个人域名） |

**强烈推荐（签名证书身份 Pin）**：在 **Settings → Secrets and variables → Actions → Variables**（也可放入 Secrets）新增：

| Variable / Secret 名称 | 必填 | 说明 |
| --- | --- | --- |
| `ANDROID_SIGNING_CERT_SHA256` | 推荐 | 正式签名证书的 SHA-256 指纹（支持 `keytool` 的 `AA:BB:...` 冒号格式或 `apksigner` 的 64 位十六进制格式，**绝不将生产 keystore 或私钥提交进仓库**）。配置后，`release.yml` 在使用生产 Secrets 构建时会调用 `scripts/version.py verify-cert-pin` 强制校验 APK 签名证书与该指纹一致，不匹配即失败阻断发布；未配置时仅输出告警。 |

### 4.3 GitHub Actions 权限与标签保护建议

1. **Workflow 权限**：无需手动创建 PAT。`.github/workflows/release.yml` 顶层声明 `permissions: contents: read`，仅最后对应的 `publish-web-release` / `publish-app-release` 作业使用内置 `GITHUB_TOKEN` 的 `permissions: contents: write` 发布 Release。
   - 在 **Settings → Actions → General → Workflow permissions** 保持默认的 `Read repository contents and packages permissions` 即可（workflow 内的显式 `permissions` 会按需授予发布作业写权限；若组织策略禁用 workflow 提升权限，则需改为允许 Actions 写入 contents）。
2. **标签保护规则（强烈推荐）**：在 **Settings → Rules → Rulesets** 为以下两条模式（以及历史 `refs/tags/v2.8.0`）配置标签保护规则，仅允许仓库维护者创建，并禁止删除或强推已存在的发布标签，从平台层加固“不可覆盖已发布版本”：
   - `refs/tags/web-v*`
   - `refs/tags/app-v*`

---

## 5. 发布前检查清单（Pre-Release Checklist）

维护者在授权创建 `web-vX.Y.Z` 或 `app-vX.Y.Z`（含预发布 `-rc.N`）前，按目标流逐项确认：

- [ ] **目标流版本号一致**：`python3 scripts/version.py check --target web`（或 `--target app`）通过，源版本文件与对应清单完全一致；另一条流无需同步变动。
- [ ] **CHANGELOG 就绪**：`CHANGELOG.md` 已将 `## [Unreleased]` 中属于本流的内容移入精确格式标题（Web 为 `## [Web X.Y.Z] - YYYY-MM-DD`，App 为 `## [App X.Y.Z] - YYYY-MM-DD`），覆盖 `Added / Changed / Fixed / Breaking / Upgrade notes`（无空节、无占位符），并保留空的 `## [Unreleased]` 供后续开发使用。两条流条目完全独立，发布 Web 不要求存在同号 App 条目，反之亦然。
- [ ] **本地标签校验通过**：`python3 scripts/version.py validate-tag web-vX.Y.Z`（或 `app-vX.Y.Z`）返回 `OK`。
- [ ] **测试与门禁全绿**：目标提交在 `main` 上 `.github/workflows/ci.yml` 相关区域全部通过。
- [ ] **数据库迁移兼容性（Web 发布）**：核对 `backend/migrations/versions/` 是否存在新迁移；确认 `alembic heads` 唯一且降级保护完整；若有新迁移，上线命令必须使用 `--migrate` 并提前完成备份与恢复演练。
- [ ] **API 与客户端兼容性**：确认 `backend/.venv/bin/python -m app.contract.typescript --check` 与 `frontend` 契约检查通过；核对 `backend/app/modules/mobile_auth/service.py` 中的 `MOBILE_API_VERSION`、`MIN_MOBILE_APP_VERSION` 与 `CAPABILITY_FEATURES` 是否需调整；新版本服务需兼容已发布客户端或在 Upgrade notes 中明示最低 App 版本要求。
- [ ] **配置兼容性（Web 发布）**：核对 `.env.example` 与 `infra/native/env/*.env.example`、`backend/app/core/config.py` 是否新增必填环境变量，如有新增须先更新生产 `/etc/run-note-production/*.env` 再切换发布。
- [ ] **产物、签名与标签保护**：App 发布须确认 5 项必填 GitHub Secrets 与推荐的 `ANDROID_SIGNING_CERT_SHA256` 证书指纹 pin 已配置；确认 `refs/tags/web-v*` 与 `refs/tags/app-v*` 标签保护规则已启用，目标标签尚未存在对应 tag 或 GitHub Release。

---

## 6. 标准发布操作步骤

### 6.1 准备发布提交（合入 `main`）

以发布 Web `2.9.0`（或 App `2.8.1`）为例，两条流互不影响：

1. 在发布准备分支上更新目标流版本并同步其清单：
   ```bash
   # Web 发布示例：
   python3 scripts/version.py set --target web 2.9.0
   # 或 App 发布示例：
   python3 scripts/version.py set --target app 2.8.1
   ```
2. 编辑 `CHANGELOG.md`：将 `## [Unreleased]` 下属于本流的内容移至 `## [Web 2.9.0] - YYYY-MM-DD`（或 `## [App 2.8.1] - YYYY-MM-DD`），并保留新的空 `## [Unreleased]` 节。
3. 本地预检：
   ```bash
   python3 scripts/version.py validate-tag web-v2.9.0   # 或 app-v2.8.1
   python3 scripts/verify.py
   ```
4. 开 PR 合入 `main`，等待 `main` 上 `.github/workflows/ci.yml` 全绿。

### 6.2 可选：发布前 Dry-Run 演练（仅限 `main`，不创建 Release）

在 GitHub Actions → **Release** → **Run workflow** 中选择分支 **`main`** 并填入 `tag = web-v2.9.0`（或 `app-v2.8.1`）触发一次 `workflow_dispatch`：
- `workflow_dispatch` 仅允许从 `refs/heads/main` 运行，且仅接受 `web-v*` / `app-v*` 标签格式；
- 填 `web-v*` 时仅执行 `validate` + Web 门禁与服务端 tarball 校验；填 `app-v*` 时仅执行 `validate` + `gate-android-unit` + `android-release` 校验；
- `publish-web-release` 与 `publish-app-release` 均被跳过，**绝不创建任何 GitHub Release**。

### 6.3 维护者授权后创建并推送 `web-v*` / `app-v*` 标签

确认 `main` 处于目标提交且 CI 全绿后，由维护者手动创建附注标签并推送：

```bash
git checkout main
git pull --ff-only origin main

# 示例 A：Web 发布
python3 scripts/version.py validate-tag web-v2.9.0
git tag -a web-v2.9.0 -m "Release web-v2.9.0"
git push origin web-v2.9.0

# 示例 B：App 发布
python3 scripts/version.py validate-tag app-v2.8.1
git tag -a app-v2.8.1 -m "Release app-v2.8.1"
git push origin app-v2.8.1
```

### 6.4 跟踪工作流与验收产物

1. 在 GitHub Actions 观察 **Release** 工作流完成：
   - **Web（`web-v*`）**：`validate` → (`gate-backend` / `gate-frontend` / `gate-infra-and-server-bundle`) → `publish-web-release`（App 作业跳过）。
     GitHub Release 附件仅包含服务端发布包 `run-note-<id>.tar.gz` 与 `run-note-<id>.tar.gz.sha256`。
   - **App（`app-v*`）**：`validate` → `gate-android-unit` → `android-release` → `publish-app-release`（Web 作业跳过）。
     GitHub Release 附件仅包含签名 APK `runnote-android-vX.Y.Z-vcNNNNNNNN.apk` 与 `.apk.sha256`。
2. 在 GitHub Releases 页面核对已发布版本：
   - 预发布标签自动标记为 **Pre-release**，正式版自动标记为 **Latest**；
   - Release 正文与 `CHANGELOG.md` 对应流章节一致。
3. App 产物下载后本地校验校验和与签名：
   ```bash
   sha256sum -c runnote-android-v2.8.1-vc20801999.apk.sha256
   apksigner verify --verbose --print-certs runnote-android-v2.8.1-vc20801999.apk
   ```
4. **发布中途失败与 Draft 恢复**：若 `publish-web-release` 或 `publish-app-release` 在创建 `--draft` 后因网络或资产上传异常失败，工作流已阻断对外发布；此时直接重跑会被“禁止覆盖已存在 Release（含 draft）”守卫拦截。请先在 GitHub Releases 页面或使用 `gh release delete <tag>` **仅删除该未发布的 Draft Release（绝不删除已正式发布的 Release）**，确认故障原因排除后再重新运行工作流。

### 6.5 部署 Web 与后端（非 Docker 原生部署）

Web 发布完成后，服务端仍按 [`docs/66-production-deployment.md`](66-production-deployment.md) 的受控原生部署流程升级（先备份与恢复演练，含新迁移时显式传 `--migrate`）：

```bash
infra/native/ops/ship.py --dry-run
# 确认无误并获授权后执行（含新迁移时加 --migrate）：
infra/native/ops/ship.py [--migrate]
```

上线后在站点「设置 → 站点设置」核对版本信息卡片显示对应 Web 版本及构建提交号。

---

## 7. 验证记录与历史说明

- 历史 `v2.7.0`–`v2.8.0` 使用单一 `VERSION` 与 `v*` 标签，其发布记录保留在 `CHANGELOG.md`。
- 双流拆分后，本地及 CI 通过 `scripts/version.py`、`backend/tests/unit/test_version.py`、`infra/native/tests/test_release_tooling.py`、`infra/native/tests/test_ci_changes.py` 与 `android-native` `ServerUrlPolicyTest` 持续守护各流独立性与无跨流漂移。
